package ai.opcoach.mailmcp.mail;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ai.opcoach.mailmcp.config.MailLimits;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class MessageBodyExtractorTest {
    private final MessageBodyExtractor extractor = new MessageBodyExtractor();
    private final MailQueryParser parser = new MailQueryParser(MailLimits.DEFAULTS);

    @Test
    void readsNativePlainTextAndReportsMissingHtml() throws Exception {
        String text = "Référence VIR-2026 — montant 1 234,56 €";
        var result = extract(message(text, "text/plain; charset=UTF-8"), Map.of("bodyFormat", "both"));
        assertEquals(text, result.textBody());
        assertEquals("", result.htmlBody());
        assertEquals("text/plain", result.metadata().textSource());
        assertEquals(text.getBytes(StandardCharsets.UTF_8).length, result.metadata().text().originalBytes());
        assertFalse(result.metadata().text().truncated());
        assertFalse(result.metadata().html().available());
    }

    @Test
    void convertsFullHtmlBeforeApplyingEitherOutputLimit() throws Exception {
        String html = "<html><head><style>" + "/* layout padding */".repeat(1500)
                + "</style></head><body><h1>Paiement reçu</h1><table><tr><td>Montant</td>"
                + "<td>1&nbsp;234,56 &euro;</td></tr><tr><td>Référence</td><td>VIR-2026-TEST</td>"
                + "</tr></table><p>Bénéficiaire : André &amp; Léa</p></body></html>";
        assertTrue(html.length() > 20_000);
        var result = extract(message(html, "text/html; charset=UTF-8"), Map.of("bodyFormat", "both", "maxHtmlBytes", 8));
        assertTrue(result.textBody().contains("Paiement reçu"));
        assertTrue(result.textBody().contains("Montant | 1 234,56 €"), result.textBody());
        assertTrue(result.textBody().contains("Référence | VIR-2026-TEST"), result.textBody());
        assertTrue(result.textBody().contains("Bénéficiaire : André & Léa"));
        assertFalse(result.textBody().contains("layout padding"));
        assertEquals("html_conversion", result.metadata().textSource());
        assertFalse(result.metadata().text().truncated());
        assertTrue(result.metadata().html().truncated());
        assertEquals(html.getBytes(StandardCharsets.UTF_8).length, result.metadata().html().originalBytes());
        assertEquals(8, result.metadata().html().returnedBytes());

        var textLimited = extract(message(html, "text/html; charset=UTF-8"),
                Map.of("bodyFormat", "both", "maxBodyBytes", 2, "maxHtmlBytes", 100_000));
        assertEquals("Pa", textLimited.textBody());
        assertEquals(html, textLimited.htmlBody());
        assertTrue(textLimited.metadata().text().truncated());
        assertFalse(textLimited.metadata().html().truncated());
        assertFalse(textLimited.textBody().contains("truncated"));
    }

    @Test
    void prefersOneNativeAlternativeRegardlessOfPartOrder() throws Exception {
        for (boolean plainFirst : new boolean[]{true, false}) {
            MimeMultipart multipart = new MimeMultipart("alternative");
            MimeBodyPart plain = part("Version native", "text/plain; charset=UTF-8");
            MimeBodyPart html = part("<p>Version HTML</p>", "text/html; charset=UTF-8");
            multipart.addBodyPart(plainFirst ? plain : html);
            multipart.addBodyPart(plainFirst ? html : plain);
            MimeMessage message = emptyMessage();
            message.setContent(multipart);
            message.setHeader("Content-Type", multipart.getContentType());
            var result = extract(message, Map.of("bodyFormat", "both"));
            assertEquals("Version native", result.textBody());
            assertEquals("text/plain", result.metadata().textSource());
            assertEquals("<p>Version HTML</p>", result.htmlBody());
        }
    }

    @Test
    void convertsHtmlWhenPlainAlternativeContainsOnlyUnicodeWhitespace() throws Exception {
        MimeMultipart multipart = new MimeMultipart("alternative");
        multipart.addBodyPart(part(" \r\n\t\u00A0\u200B", "text/plain; charset=UTF-8"));
        multipart.addBodyPart(part("<p>Reçu : 42 &euro;</p>", "text/html; charset=UTF-8"));
        MimeMessage message = emptyMessage();
        message.setContent(multipart);
        message.setHeader("Content-Type", multipart.getContentType());
        var result = extract(message, Map.of());
        assertEquals("Reçu : 42 €", result.textBody());
        assertEquals("", result.htmlBody());
        assertNull(result.metadata().html().originalBytes());
        assertNull(result.metadata().html().available());
    }

    @Test
    void combinesMixedBodySegmentsWithoutDownloadingAttachments() throws Exception {
        MimeMultipart mixed = new MimeMultipart("mixed");
        mixed.addBodyPart(part("Introduction", "text/plain; charset=UTF-8"));
        mixed.addBodyPart(part("<p>Détail : 5 &euro;</p>", "text/html; charset=UTF-8"));
        MimeBodyPart attachment = new MimeBodyPart() {
            @Override public InputStream getInputStream() { throw new AssertionError("Attachment must not be downloaded"); }
        };
        attachment.setFileName("facture.pdf");
        attachment.setDisposition("attachment");
        attachment.setHeader("Content-Type", "application/pdf");
        mixed.addBodyPart(attachment);
        MimeMessage message = emptyMessage();
        message.setContent(mixed);
        message.setHeader("Content-Type", mixed.getContentType());
        var result = extract(message, Map.of("bodyFormat", "both"));
        assertEquals("Introduction\n\nDétail : 5 €", result.textBody());
        assertEquals("part-3", result.attachments().getFirst().attachmentId());
        assertEquals("facture.pdf", result.attachments().getFirst().filename());
    }

    @Test
    void preservesParagraphsListsAndRowsAndExcludesHiddenContent() throws Exception {
        String html = "<head><style>.secret { display: none; }</style><title>Invisible title</title></head>"
                + "<body><!-- secret comment --><script>secret script</script><template>secret template</template>"
                + "<div hidden>secret hidden</div><div style='DISPLAY: none'>secret inline</div>"
                + "<div style='visibility:hidden'>secret visibility</div><p class='secret'>secret CSS</p>"
                + "<h2>Titre</h2><p>Premier    paragraphe.</p><p>Deuxième paragraphe.</p>"
                + "<ul><li>Élément un</li><li>Élément deux</li></ul>"
                + "<table><tr><th>Devise</th><th>Montant</th></tr><tr><td>EUR</td><td>42,00</td></tr></table>"
                + "<img src='http://127.0.0.1:1/tracking'><link rel='stylesheet' href='http://127.0.0.1:1/x.css'></body>";
        var result = extract(message(html, "text/html; charset=UTF-8"), Map.of("bodyFormat", "text"));
        String text = result.textBody();
        assertFalse(text.contains("secret"), text);
        assertFalse(text.contains("Invisible"));
        assertTrue(text.contains("Premier paragraphe.\n\nDeuxième paragraphe."), text);
        assertTrue(text.contains("- Élément un\n- Élément deux"), text);
        assertTrue(text.contains("Devise | Montant\nEUR | 42,00"), text);
        assertFalse(text.contains("\n\n\n"));
    }

    @ParameterizedTest
    @CsvSource({"1,''", "2,é", "4,é", "5,é€", "8,é€", "9,é€😀", "10,é€😀Z"})
    void neverSplitsUtf8Characters(int limit, String expected) throws Exception {
        var result = extract(message("é€😀Z", "text/plain; charset=UTF-8"), Map.of("maxBodyBytes", limit));
        assertEquals(expected, result.textBody());
        assertEquals(10, result.metadata().text().originalBytes());
        assertEquals(expected.getBytes(StandardCharsets.UTF_8).length, result.metadata().text().returnedBytes());
        assertEquals(limit, result.metadata().text().limitBytes());
        assertEquals(limit < 10, result.metadata().text().truncated());
        assertFalse(result.textBody().contains("\uFFFD"));
    }

    @Test
    void handlesHtmlOnlySelectionAndUnavailableBodies() throws Exception {
        var html = extract(message("<p>Bonjour</p>", "text/html; charset=UTF-8"), Map.of("bodyFormat", "html"));
        assertEquals("", html.textBody());
        assertFalse(html.metadata().text().requested());
        assertNull(html.metadata().textSource());
        assertEquals("<p>Bonjour</p>", html.htmlBody());
        var plain = extract(message("Bonjour", "text/plain; charset=UTF-8"), Map.of("bodyFormat", "html"));
        assertEquals("", plain.htmlBody());
        assertFalse(plain.metadata().html().available());
        var empty = extract(message(" \n", "text/plain; charset=UTF-8"), Map.of("bodyFormat", "both"));
        assertFalse(empty.metadata().text().available());
        assertEquals(0, empty.metadata().text().originalBytes());
    }

    @Test
    void decodesMimeTransferEncodingCharsetsAndHtmlEntities() throws Exception {
        MimeMessage encoded = raw("Content-Type: text/html; charset=windows-1252\r\n"
                + "Content-Transfer-Encoding: quoted-printable\r\n\r\n"
                + "<p>R=E9f=E9rence : Andr=E9 &amp; L=E9a, 42 =80</p>");
        assertEquals("Référence : André & Léa, 42 €", extract(encoded, Map.of()).textBody());
        String content = "Échéance 😀";
        MimeMessage base64 = raw("Content-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
                + Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8)));
        assertEquals(content, extract(base64, Map.of()).textBody());
        // Explicit raw bytes test charset detection without a MIME charset.
        byte[] raw = ("Content-Type: text/html\r\n\r\n<meta charset='windows-1252'><p>Andr\u00E9</p>")
                .getBytes(CharsetHolder.WINDOWS_1252);
        assertEquals("André", extract(new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(raw)), Map.of()).textBody());
    }

    @Test
    void rejectsUndecodableBytesAndUnknownCharsets() throws Exception {
        assertThrows(MailOperationException.class, () -> extract(raw("Content-Type: text/plain; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: base64\r\n\r\n/w=="), Map.of()));
        assertThrows(MailOperationException.class, () -> extract(raw("Content-Type: text/plain; charset=not-a-charset\r\n\r\nx"), Map.of()));
    }

    @Test
    void enforcesActualDecodedSourceBudgetForUnknownOrInaccurateReportedSizes() throws Exception {
        for (int reported : new int[]{-1, 1}) {
            MimeMessage source = new MimeMessage(Session.getInstance(new Properties())) {
                @Override public int getSize() { return reported; }
            };
            source.setText("é".repeat(100), "UTF-8");
            source.setHeader("Content-Type", "text/plain; charset=UTF-8");
            assertThrows(MessageSourceLimitException.class,
                    () -> extractor.extract(source, parser.getMessage(Map.of("uid", "1")), 100));
        }
        assertThrows(MessageSourceLimitException.class,
                () -> extractor.extract(message("X".repeat(200), "text/plain"), parser.getMessage(Map.of("uid", "1")), 100));
    }

    @Test
    void boundsMimeDepthAndPartCount() throws Exception {
        MimeBodyPart nested = part("body", "text/plain; charset=UTF-8");
        for (int i = 0; i < 66; i++) {
            MimeMultipart multipart = new MimeMultipart();
            multipart.addBodyPart(nested);
            MimeBodyPart parent = new MimeBodyPart();
            parent.setContent(multipart);
            parent.setHeader("Content-Type", multipart.getContentType());
            nested = parent;
        }
        MimeMultipart root = new MimeMultipart();
        root.addBodyPart(nested);
        MimeMessage deep = emptyMessage();
        deep.setContent(root);
        deep.setHeader("Content-Type", root.getContentType());
        assertThrows(MessageSourceLimitException.class, () -> extract(deep, Map.of()));
        MimeMultipart many = new MimeMultipart();
        for (int i = 0; i < 1001; i++) many.addBodyPart(part("x", "text/plain; charset=UTF-8"));
        MimeMessage wide = emptyMessage();
        wide.setContent(many);
        wide.setHeader("Content-Type", many.getContentType());
        assertThrows(MessageSourceLimitException.class, () -> extract(wide, Map.of()));
    }

    @Test
    void boundsEncapsulatedMessageBeforeMaterializingIt() throws Exception {
        MimeMessage source = new MimeMessage(Session.getInstance(new Properties())) {
            @Override public int getSize() { return -1; }
            @Override public boolean isMimeType(String type) { return type.equals("message/rfc822"); }
            @Override public InputStream getInputStream() {
                return new ByteArrayInputStream(("Content-Type: text/plain\r\n\r\n" + "x".repeat(200)).getBytes(StandardCharsets.US_ASCII));
            }
            @Override public Object getContent() { throw new AssertionError("Unbounded nested decoding is forbidden"); }
        };
        assertThrows(MessageSourceLimitException.class,
                () -> extractor.extract(source, parser.getMessage(Map.of("uid", "1")), 100));
    }

    @Test
    void appliesUtf8LimitToHtmlWithoutAHiddenCharacterCeiling() throws Exception {
        String html = "é€😀" + "x".repeat(25_000);
        var result = extract(message(html, "text/html; charset=UTF-8"), Map.of("bodyFormat", "html", "maxHtmlBytes", 8));
        assertEquals("é€", result.htmlBody());
        assertEquals(5, result.metadata().html().returnedBytes());
        var full = extract(message(html, "text/html; charset=UTF-8"), Map.of("bodyFormat", "html", "maxHtmlBytes", 100_000));
        assertEquals(html, full.htmlBody());
        assertFalse(full.metadata().html().truncated());
    }

    private MessageBodyExtractor.ExtractedBody extract(MimeMessage message, Map<String, Object> arguments) {
        var request = new java.util.HashMap<>(arguments);
        request.put("uid", "1");
        return extractor.extract(message, parser.getMessage(request), MailLimits.SOURCE_BYTES_CEILING);
    }
    private static MimeMessage message(String content, String type) throws Exception {
        MimeMessage message = emptyMessage();
        message.setContent(content, type);
        message.setHeader("Content-Type", type);
        return message;
    }
    private static MimeBodyPart part(String content, String type) throws Exception {
        MimeBodyPart part = new MimeBodyPart();
        part.setContent(content, type);
        part.setHeader("Content-Type", type);
        return part;
    }
    private static MimeMessage emptyMessage() { return new MimeMessage(Session.getInstance(new Properties())); }
    private static MimeMessage raw(String message) throws Exception {
        return new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(message.getBytes(StandardCharsets.US_ASCII)));
    }
    private static final class CharsetHolder {
        private static final java.nio.charset.Charset WINDOWS_1252 = java.nio.charset.Charset.forName("windows-1252");
    }
}
