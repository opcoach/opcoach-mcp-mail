package org.opcoach.mailmcp.mail;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.Folder;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opcoach.mailmcp.history.SendAttempt;
import org.opcoach.mailmcp.history.SendHistoryQuery;
import org.opcoach.mailmcp.config.ConnectionSecurity;
import org.opcoach.mailmcp.config.MailConfiguration;
import org.opcoach.mailmcp.config.MailEndpoint;
import org.opcoach.mailmcp.config.MailLimits;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JakartaMailSenderTest {
    @TempDir Path directory;

    @Test
    void sendsHtmlEmailWithAttachmentAndCopiesToSentMailbox() throws Exception {
        ServerSetup smtp = new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP);
        ServerSetup imap = new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP);
        GreenMail greenMail = new GreenMail(new ServerSetup[]{smtp, imap});
        greenMail.start();
        try {
            greenMail.setUser("training@example.com", "training@example.com", "secret");
            greenMail.setUser("recipient@example.com", "recipient@example.com", "secret");
            MailConfiguration configuration = configuration(greenMail.getSmtp().getPort(), greenMail.getImap().getPort(), "reply@example.com");
            MailApplicationService service = new MailApplicationService(configuration, "secret");
            String contentBase64 = Base64.getEncoder().encodeToString("fake content".getBytes(StandardCharsets.UTF_8));

            SendEmailResult result = (SendEmailResult) service.sendEmail(Map.of(
                    "to", List.of("recipient@example.com"),
                    "subject", "Processing result",
                    "textBody", "Hello, processing is complete.",
                    "htmlBody", "<h1>Processing complete</h1><p>The result is available.</p>",
                    "attachments", List.of(Map.of(
                            "filename", "result.txt",
                            "contentType", "text/plain",
                            "contentBase64", contentBase64
                    ))
            ));

            assertEquals("sent", result.status());
            assertEquals("saved", result.sentCopyStatus());
            assertNotNull(result.messageId());
            assertTrue(greenMail.waitForIncomingEmail(5_000, 1));
            MimeMessage received = greenMail.getReceivedMessages()[0];
            assertEquals("Processing result", received.getSubject());
            assertEquals("reply@example.com", received.getHeader("Reply-To", null));
            assertTrue(received.isMimeType("multipart/*"));
            assertSentCopyExists(configuration, "secret");
            var attempts = ((SendHistoryQuery.Page) service.listSendAttempts(Map.of())).attempts();
            assertEquals(1, attempts.size());
            var attempt = attempts.getFirst();
            assertEquals(SendAttempt.Status.ACCEPTED, attempt.status());
            assertEquals(SendAttempt.CopyStatus.SAVED, attempt.sentCopy());
            assertEquals(result.messageId(), attempt.messageId());
            assertEquals(List.of("recipient@example.com"), attempt.recipients());
            assertEquals("Processing result", attempt.subject());
        } finally {
            greenMail.stop();
        }
    }

    @Test
    void keepsSmtpAcceptanceWhenCopyAndGeneralAuditFail() {
        GreenMail mail = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
        mail.start();
        try {
            mail.setUser("training@example.com", "training@example.com", "secret");
            int port = mail.getSmtp().getPort();
            var service = new MailApplicationService(configuration(port, port), "secret",
                    event -> { throw new IllegalStateException("Audit unavailable"); });
            SendEmailResult result = (SendEmailResult) service.sendEmail(arguments());
            assertEquals("sent", result.status());
            assertTrue(result.sentCopyStatus().startsWith("failed:"));
            var entry = ((SendHistoryQuery.Page) service.listSendAttempts(Map.of())).attempts().getFirst();
            assertEquals(SendAttempt.Status.ACCEPTED, entry.status());
            assertEquals(SendAttempt.CopyStatus.FAILED, entry.sentCopy());
        } finally {
            mail.stop();
        }
    }

    @Test
    void recordsValidationAndAuthenticationFailuresWithoutRawPayload() {
        GreenMail mail = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
        mail.start();
        try {
            mail.setUser("training@example.com", "training@example.com", "secret");
            int port = mail.getSmtp().getPort();
            var service = new MailApplicationService(configuration(port, port), "not-the-password");
            assertThrows(IllegalArgumentException.class, () -> service.sendEmail(Map.of("textBody", "private content")));
            assertThrows(MailOperationException.class, () -> service.sendEmail(arguments()));
            var attempts = ((SendHistoryQuery.Page) service.listSendAttempts(Map.of("status", "failed"))).attempts();
            assertEquals(2, attempts.size());
            assertTrue(attempts.getFirst().detail().contains("authentication"));
            assertFalse(attempts.toString().contains("private content"));
            assertFalse(attempts.toString().contains("hidden@example.com"));
            assertFalse(attempts.toString().contains("not-the-password"));
        } finally {
            mail.stop();
        }
    }

    @Test
    void doesNotSendWhenTheInitialHistoryEntryCannotBeWritten() throws Exception {
        GreenMail mail = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
        mail.start();
        try {
            mail.setUser("training@example.com", "training@example.com", "secret");
            int port = mail.getSmtp().getPort();
            Files.createFile(directory.resolve("config.properties.send-history"));
            var service = new MailApplicationService(configuration(port, port), "secret");
            var error = assertThrows(MailOperationException.class, () -> service.sendEmail(arguments()));
            assertTrue(error.getMessage().contains("No email was sent"));
            assertEquals(0, mail.getReceivedMessages().length);
        } finally {
            mail.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void distinguishesExplicitSmtpRefusalFromConnectionLossAfterData(boolean refused) throws Exception {
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newSingleThreadExecutor()) {
            listener.setSoTimeout(4000);
            var peer = executor.submit(() -> {
                try (var socket = listener.accept()) {
                    socket.setSoTimeout(4000);
                    var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII));
                    reply(out, "220 localhost SMTP test");
                    String command;
                    while ((command = in.readLine()) != null) {
                        if (command.startsWith("EHLO")) {
                            reply(out, "250-localhost\r\n250 AUTH PLAIN");
                        } else if (command.startsWith("AUTH PLAIN")) {
                            reply(out, "235 Authenticated");
                        } else if (command.equals("DATA")) {
                            reply(out, "354 End with a single dot");
                            while ((command = in.readLine()) != null && !".".equals(command)) {
                                // Consume the body to reach the final SMTP response.
                            }
                            assertEquals(".", command);
                            if (!refused) {
                                return null;
                            }
                            reply(out, "554 Rejected by test server");
                        } else if (command.equals("QUIT")) {
                            reply(out, "221 Goodbye");
                            return null;
                        } else {
                            reply(out, "250 OK");
                        }
                    }
                }
                return null;
            });
            var service = new MailApplicationService(configuration(listener.getLocalPort(), listener.getLocalPort()), "secret");
            assertThrows(MailOperationException.class, () -> service.sendEmail(arguments()));
            peer.get(5, TimeUnit.SECONDS);
            SendAttempt entry = ((SendHistoryQuery.Page) service.listSendAttempts(Map.of())).attempts().getFirst();
            assertEquals(refused ? SendAttempt.Status.FAILED : SendAttempt.Status.UNCERTAIN, entry.status());
            assertEquals(refused ? 554 : null, entry.smtpCode());
            assertEquals(SendAttempt.CopyStatus.NOT_ATTEMPTED, entry.sentCopy());
        }
    }

    private static void reply(BufferedWriter out, String line) throws java.io.IOException {
        out.write(line + "\r\n");
        out.flush();
    }

    private static Map<String, Object> arguments() {
        return Map.of("to", List.of("recipient@example.com"), "bcc", List.of("hidden@example.com"),
                "subject", "Test", "textBody", "private content");
    }

    private static void assertSentCopyExists(MailConfiguration configuration, String password) throws Exception {
        Session session = Session.getInstance(JakartaMailSessions.imapProperties(configuration.imap()));
        try (Store store = session.getStore(JakartaMailSessions.imapProtocol(configuration.imap()))) {
            store.connect(configuration.imap().host(), configuration.imap().port(), configuration.username(), password);
            Folder sent = store.getFolder(configuration.sentMailbox());
            sent.open(Folder.READ_ONLY);
            try {
                assertEquals(1, sent.getMessageCount());
            } finally {
                sent.close(false);
            }
        }
    }

    private MailConfiguration configuration(int smtpPort, int imapPort) {
        return configuration(smtpPort, imapPort, "");
    }

    private MailConfiguration configuration(int smtpPort, int imapPort, String replyToAddress) {
        return new MailConfiguration(
                "default",
                new MailEndpoint("127.0.0.1", imapPort, ConnectionSecurity.NONE),
                new MailEndpoint("127.0.0.1", smtpPort, ConnectionSecurity.NONE),
                "training@example.com",
                "training@example.com",
                "MCP Training",
                replyToAddress,
                List.of("INBOX"),
                "Sent",
                "Trash",
                MailLimits.DEFAULTS,
                directory.resolve("config.properties"),
                directory.resolve("audit.log")
        );
    }
}
