package org.opcoach.mailmcp.mail;

import jakarta.activation.DataHandler;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Address;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import org.opcoach.mailmcp.config.MailConfiguration;
import org.opcoach.mailmcp.history.SendAttempt;

import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

public final class JakartaMailSender {

    private final MailConfiguration configuration;
    private final String password;

    public JakartaMailSender(MailConfiguration configuration, String password) {
        this.configuration = configuration;
        this.password = password;
    }

    public SendEmailResult send(SendEmailCommand command, Consumer<String> accepted) {
        Session smtpSession = Session.getInstance(JakartaMailSessions.smtpProperties(configuration.smtp()));
        MimeMessage message;
        String messageId;
        try {
            message = buildMessage(smtpSession, command);
            messageId = message.getMessageID();
        } catch (MessagingException | UnsupportedEncodingException exception) {
            throw new SmtpSendException(SendAttempt.Status.FAILED, "Could not prepare the email.", null, exception);
        }
        sendMessage(smtpSession, message, () -> accepted.accept(messageId));
        String copyStatus = appendToSent(message);
        return new SendEmailResult(
                "sent", messageId, command.allRecipients(), command.html(), copyStatus, configuration.sentMailbox());
    }

    private MimeMessage buildMessage(Session session, SendEmailCommand command) throws MessagingException, UnsupportedEncodingException {
        MimeMessage message = new MimeMessage(session);
        var identity = command.sendingIdentity();
        if (identity != null) {
            requireIdentity(command);
            message.setFrom(new InternetAddress(identity.address(), identity.displayName(), "UTF-8"));
            message.setReplyTo(new Address[]{new InternetAddress(identity.replyTo())});
            message.setHeader("Content-Language", identity.language());
        } else {
            message.setFrom(new InternetAddress(configuration.fromAddress(), configuration.fromName(), "UTF-8"));
            if (!configuration.replyToAddress().isBlank()) message.setReplyTo(InternetAddress.parse(configuration.replyToAddress(), false));
        }
        addRecipients(message, Message.RecipientType.TO, command.to());
        addRecipients(message, Message.RecipientType.CC, command.cc());
        addRecipients(message, Message.RecipientType.BCC, command.bcc());
        message.setSubject(command.subject(), "UTF-8");
        message.setSentDate(Date.from(Instant.now()));
        setMessageContent(message, command);
        message.saveChanges();
        if (!command.idempotencyKey().isEmpty()) message.setHeader("Message-ID", stableMessageId(command.idempotencyKey()));
        return message;
    }

    private String stableMessageId(String key) {
        try {
            byte[] bytes = (configuration.profile() + "\n" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return "<" + java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) + "@mail.brainmotor.invalid>";
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    /** Rejects forged sender/header fields before recording or connecting to SMTP. */
    void requireIdentity(SendEmailCommand command) {
        if (command.sendingIdentity() == null) return;
        if (!org.opcoach.mailmcp.config.SendingIdentityAddress.normalize(configuration.fromAddress()).equals(command.sendingIdentity().address()))
            throw new IllegalArgumentException("Sender is not authorized by this profile.");
        TrustedSendingIdentity.line(command.subject(), 998);
        for (String recipient : command.allRecipients()) {
            org.opcoach.mailmcp.config.SendingIdentityAddress.normalize(recipient);
        }
        for (var attachment : command.attachments()) {
            TrustedSendingIdentity.line(attachment.filename(), 255);
            TrustedSendingIdentity.line(attachment.contentType(), 160);
        }
    }

    private void sendMessage(Session session, MimeMessage message, Runnable accepted) {
        String protocol = JakartaMailSessions.smtpProtocol(configuration.smtp());
        Transport transport = null;
        try {
            transport = session.getTransport(protocol);
            transport.connect(configuration.smtp().host(), configuration.smtp().port(), configuration.username(), password);
        } catch (MessagingException exception) {
            closeTransport(transport);
            String detail = exception instanceof AuthenticationFailedException
                    ? "SMTP authentication failed. Check the account password." : "Could not connect to the SMTP server.";
            throw new SmtpSendException(SendAttempt.Status.FAILED, detail, null, exception);
        }
        try {
            transport.sendMessage(message, message.getAllRecipients());
            accepted.run();
        } catch (MessagingException exception) {
            throw SmtpSendException.transmissionFailure(exception);
        } finally {
            closeTransport(transport);
        }
    }

    private static void closeTransport(Transport transport) {
        if (transport != null) {
            try {
                transport.close();
            } catch (MessagingException | RuntimeException ignored) {
                // A failed QUIT does not change the result of SMTP DATA.
            }
        }
    }

    private void setMessageContent(MimeMessage message, SendEmailCommand command) throws MessagingException {
        if (command.attachments().isEmpty()) {
            if (command.html()) {
                message.setContent(alternative(command.textBody(), command.htmlBody()));
            } else {
                message.setText(command.textBody(), "UTF-8");
            }
            return;
        }

        MimeBodyPart body = new MimeBodyPart();
        if (command.html()) {
            body.setContent(alternative(command.textBody(), command.htmlBody()));
        } else {
            body.setText(command.textBody(), "UTF-8");
        }

        MimeMultipart mixed = new MimeMultipart("mixed");
        mixed.addBodyPart(body);
        for (AttachmentPayload attachment : command.attachments()) {
            mixed.addBodyPart(attachmentPart(attachment));
        }
        message.setContent(mixed);
    }

    private MimeMultipart alternative(String textBody, String htmlBody) throws MessagingException {
        MimeMultipart alternative = new MimeMultipart("alternative");
        MimeBodyPart text = new MimeBodyPart();
        text.setText(textBody == null || textBody.isBlank() ? htmlToText(htmlBody) : textBody, "UTF-8");
        alternative.addBodyPart(text);

        MimeBodyPart html = new MimeBodyPart();
        html.setContent(htmlBody, "text/html; charset=UTF-8");
        alternative.addBodyPart(html);
        return alternative;
    }

    private MimeBodyPart attachmentPart(AttachmentPayload attachment) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        ByteArrayDataSource dataSource = new ByteArrayDataSource(attachment.content(), attachment.contentType());
        part.setDataHandler(new DataHandler(dataSource));
        part.setFileName(attachment.filename());
        part.setDisposition(Message.ATTACHMENT);
        return part;
    }

    private String appendToSent(MimeMessage message) {
        if (!configuration.receivingEnabled()) return "not_configured";
        try {
            Session imapSession = Session.getInstance(JakartaMailSessions.imapProperties(configuration.imap()));
            return appendToSent(imapSession, message);
        } catch (MessagingException | RuntimeException exception) {
            return "failed: " + exception.getClass().getSimpleName();
        }
    }

    private String appendToSent(Session imapSession, MimeMessage message) throws MessagingException {
        String protocol = JakartaMailSessions.imapProtocol(configuration.imap());
        try (Store store = imapSession.getStore(protocol)) {
            store.connect(configuration.imap().host(), configuration.imap().port(), configuration.username(), password);
            Folder sent = store.getFolder(configuration.sentMailbox());
            if (!sent.exists()) {
                sent.create(Folder.HOLDS_MESSAGES);
            }
            sent.open(Folder.READ_WRITE);
            try {
                sent.appendMessages(new Message[]{message});
                return "saved";
            } finally {
                sent.close(false);
            }
        }
    }

    private static void addRecipients(MimeMessage message, Message.RecipientType type, List<String> recipients) throws MessagingException {
        if (recipients == null || recipients.isEmpty()) {
            return;
        }
        for (String recipient : recipients) {
            Address[] addresses = InternetAddress.parse(recipient, false);
            message.addRecipients(type, addresses);
        }
    }

    private static String htmlToText(String html) {
        if (html == null) {
            return "";
        }
        return html
                .replaceAll("(?is)<style.*?</style>", " ")
                .replaceAll("(?is)<script.*?</script>", " ")
                .replaceAll("(?s)<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
