package ai.opcoach.mailmcp.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.internet.MimeMessage;
import org.jsoup.Jsoup;
import ai.opcoach.mailmcp.security.DataLimiter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Full body extraction for getMessage, independent of legacy search snippets. */
final class MessageBodyExtractor {
    private static final int MAX_DEPTH = 64;
    private static final int MAX_PARTS = 1_000;
    private final ReadableHtmlText htmlText = new ReadableHtmlText();

    ExtractedBody extract(Part root, GetMessageQuery query, int maxSourceBytes) {
        try {
            if (root.getSize() > maxSourceBytes) throw sourceLimit(maxSourceBytes);
            SourceBudget budget = new SourceBudget(maxSourceBytes);
            List<AttachmentInfo> attachments = new ArrayList<>();
            Bodies bodies = visit(root, "part-1", true, 0, budget, attachments, query.effectiveFormat());
            boolean textRequested = query.effectiveFormat().includesText();
            boolean htmlRequested = query.effectiveFormat().includesHtml();
            String text = textRequested && bodies.text() != null ? bodies.text() : "";
            String html = htmlRequested && bodies.html() != null ? bodies.html() : "";
            String limitedText = DataLimiter.truncateUtf8Content(text, query.maxBodyBytes());
            String limitedHtml = DataLimiter.truncateUtf8Content(html, query.maxHtmlBytes());
            BodyMetadata metadata = new BodyMetadata(textRequested ? bodies.textSource() : null,
                    size(textRequested, bodies.text() != null, text, limitedText, query.maxBodyBytes()),
                    size(htmlRequested, bodies.html() != null, html, limitedHtml, query.maxHtmlBytes()));
            return new ExtractedBody(limitedText, limitedHtml, List.copyOf(attachments), metadata);
        } catch (MessagingException | IOException exception) {
            throw new MailOperationException("Unable to decode the MIME message body: " + exception.getMessage(), exception);
        }
    }

    private Bodies visit(Part part, String id, boolean root, int depth, SourceBudget budget,
                         List<AttachmentInfo> attachments, BodyFormat format) throws MessagingException, IOException {
        if (depth > MAX_DEPTH || ++budget.parts > MAX_PARTS) {
            throw new MessageSourceLimitException("Message MIME structure exceeds the safety limit (depth "
                    + MAX_DEPTH + ", parts " + MAX_PARTS + "). No complete body was extracted.");
        }
        if (!root && MimeMessageExtractor.isAttachment(part)) {
            attachments.add(MimeMessageExtractor.info(part, id));
            return Bodies.EMPTY;
        }
        if (part.isMimeType("text/plain")) {
            String text = readText(part, budget, false);
            return exploitable(text) ? new Bodies(text, null, "text/plain") : Bodies.EMPTY;
        }
        if (part.isMimeType("text/html")) {
            String html = readText(part, budget, true);
            String text = format.includesText() ? htmlText.convert(html) : null;
            if (!exploitable(text)) text = null;
            return new Bodies(text, html, text == null ? null : "html_conversion");
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            boolean alternative = part.isMimeType("multipart/alternative");
            Bodies result = Bodies.EMPTY;
            for (int index = 0; index < multipart.getCount(); index++) {
                Bodies next = visit(multipart.getBodyPart(index), MimeMessageExtractor.childId(id, index + 1, root),
                        false, depth + 1, budget, attachments, format);
                result = alternative ? alternative(result, next) : combine(result, next);
            }
            return result;
        }
        if (part.isMimeType("message/rfc822")) {
            // Bound encapsulated MIME input before Jakarta Mail materializes the nested message.
            byte[] nested = readDecodedBytes(part, budget);
            MimeMessage message = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(nested));
            return visit(message, MimeMessageExtractor.childId(id, 1, root), false, depth + 1, budget, attachments, format);
        }
        return Bodies.EMPTY;
    }

    private static Bodies alternative(Bodies previous, Bodies next) {
        boolean useNextText = next.text() != null && (previous.text() == null
                || "text/plain".equals(next.textSource()) || !"text/plain".equals(previous.textSource()));
        return new Bodies(useNextText ? next.text() : previous.text(), next.html() == null ? previous.html() : next.html(),
                useNextText ? next.textSource() : previous.textSource());
    }

    private static Bodies combine(Bodies first, Bodies second) {
        String text = join(first.text(), second.text());
        String source = "html_conversion".equals(first.textSource()) || "html_conversion".equals(second.textSource())
                ? "html_conversion" : text == null ? null : "text/plain";
        return new Bodies(text, join(first.html(), second.html()), source);
    }

    private static String join(String first, String second) {
        if (first == null) return second;
        if (second == null) return first;
        return first + "\n\n" + second;
    }

    private static boolean exploitable(String text) {
        return text != null && text.codePoints().anyMatch(value -> !Character.isWhitespace(value)
                && !Character.isSpaceChar(value) && value != 0x200B && value != 0xFEFF);
    }

    private static String readText(Part part, SourceBudget budget, boolean html) throws MessagingException, IOException {
        byte[] content = readDecodedBytes(part, budget);
        String declared = new ContentType(part.getContentType()).getParameter("charset");
        Charset charset;
        try {
            if (declared != null) charset = Charset.forName(MimeUtility.javaCharset(declared));
            else if (html) charset = Jsoup.parse(new ByteArrayInputStream(content), null, "").charset();
            else charset = StandardCharsets.US_ASCII;
        } catch (IllegalArgumentException exception) {
            throw new MailOperationException("Unsupported MIME body charset: " + declared, exception);
        }
        try {
            String decoded = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(content)).toString();
            return decoded.startsWith("\uFEFF") ? decoded.substring(1) : decoded;
        } catch (CharacterCodingException exception) {
            throw new MailOperationException("Message body cannot be decoded completely with charset " + charset.name() + ".", exception);
        }
    }

    private static byte[] readDecodedBytes(Part part, SourceBudget budget) throws MessagingException, IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = part.getInputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer, 0, Math.min(buffer.length, budget.remaining + 1))) != -1) {
                if (count > budget.remaining) throw sourceLimit(budget.limit);
                budget.remaining -= count;
                bytes.write(buffer, 0, count);
            }
        }
        return bytes.toByteArray();
    }

    private static BodyMetadata.BodySize size(boolean requested, boolean available, String original, String returned, int limit) {
        if (!requested) return BodyMetadata.BodySize.unrequested(limit);
        int originalBytes = original.getBytes(StandardCharsets.UTF_8).length;
        int returnedBytes = returned.getBytes(StandardCharsets.UTF_8).length;
        return new BodyMetadata.BodySize(true, available, originalBytes > returnedBytes, originalBytes, returnedBytes, limit);
    }

    private static MessageSourceLimitException sourceLimit(int limit) {
        return new MessageSourceLimitException("Message source exceeds the " + limit
                + " byte safety limit. No complete body was extracted.");
    }

    record ExtractedBody(String textBody, String htmlBody, List<AttachmentInfo> attachments, BodyMetadata metadata) { }
    private record Bodies(String text, String html, String textSource) {
        private static final Bodies EMPTY = new Bodies(null, null, null);
    }
    private static final class SourceBudget {
        private final int limit;
        private int remaining;
        private int parts;
        private SourceBudget(int limit) { this.limit = limit; this.remaining = limit; }
    }
}
