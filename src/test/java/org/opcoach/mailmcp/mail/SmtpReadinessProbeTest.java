/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.mail;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opcoach.mailmcp.config.*;
import org.opcoach.mailmcp.history.*;
import com.icegreen.greenmail.util.*;

/** Actual SMTP AUTH/MAIL/RSET tests prove that readiness never supplies recipients or message data. */
class SmtpReadinessProbeTest {
    @TempDir Path root;

    /** AUTH success and an accepted sender envelope are positively verified, with RSET/QUIT and no message commands. */
    @Test void verifiesOnlyTheAuthenticatedSenderEnvelope() throws Exception {
        String password = UUID.randomUUID().toString();
        try (var smtp = new EnvelopeServer("login", password, true, true)) {
            var result = new SmtpReadinessProbe().check(configuration(smtp.port(), "alias@example.test", ConnectionSecurity.NONE), password, "alias@example.test");
            assertTrue(result.ready(), result::toString); assertEquals("PASSED", result.capabilities().get("authentication"));
            assertEquals("PASSED", result.capabilities().get("senderAuthority"));
            assertTrue(smtp.commands.containsAll(List.of("AUTH", "MAIL", "RSET"))); assertFalse(smtp.submission.get());
        }
    }

    /** Wrong credentials, unsupported authenticated verification and rejected sender authority cannot turn green. */
    @Test void rejectsBadPasswordAnonymousRelayAndSenderRejection() throws Exception {
        String password = UUID.randomUUID().toString();
        try (var smtp = new EnvelopeServer("login", password, true, true)) {
            var result = new SmtpReadinessProbe().check(configuration(smtp.port(), "sender@example.test", ConnectionSecurity.NONE), "wrong-fixture", "sender@example.test");
            assertFalse(result.ready()); assertEquals("AUTHENTICATION_FAILED", result.reason()); assertFalse(smtp.commands.contains("MAIL")); assertFalse(smtp.submission.get());
        }
        try (var smtp = new EnvelopeServer("login", password, false, true)) {
            var result = new SmtpReadinessProbe().check(configuration(smtp.port(), "sender@example.test", ConnectionSecurity.NONE), password, "sender@example.test");
            assertFalse(result.ready()); assertTrue(Set.of("VERIFICATION_UNSUPPORTED", "AUTHENTICATION_FAILED").contains(result.reason())); assertFalse(smtp.submission.get());
        }
        try (var smtp = new EnvelopeServer("login", password, true, false)) {
            var result = new SmtpReadinessProbe().check(configuration(smtp.port(), "alias@example.test", ConnectionSecurity.NONE), password, "alias@example.test");
            assertFalse(result.ready()); assertEquals("SENDER_NOT_AUTHORIZED", result.reason()); assertFalse(smtp.submission.get());
        }
    }

    /** Required TLS cannot silently downgrade and an unconfigured alias causes no SMTP connection. */
    @Test void enforcesTlsAndExactConfiguredAddress() throws Exception {
        String password = UUID.randomUUID().toString();
        try (var smtp = new EnvelopeServer("login", password, true, true)) {
            var result = new SmtpReadinessProbe().check(configuration(smtp.port(), "sender@example.test", ConnectionSecurity.STARTTLS), password, "sender@example.test");
            assertFalse(result.ready()); assertEquals("TLS_FAILED", result.reason()); assertEquals("FAILED", result.capabilities().get("tls")); assertFalse(smtp.commands.contains("AUTH"));
        }
        try (var smtp = new EnvelopeServer("login", password, true, true)) {
            var result = new SmtpReadinessProbe().check(configuration(smtp.port(), "sender@example.test", ConnectionSecurity.NONE), password, "forwarder@example.test");
            assertFalse(result.ready()); assertEquals("SENDER_NOT_AUTHORIZED", result.reason()); assertTrue(smtp.commands.isEmpty());
        }
    }

    /** A real manager-owned SMTP-only runtime is attestable; checking creates no message or send-history entry. */
    @Test void attestsActualRuntimeAndSupportsSendingWithoutImap() throws Exception {
        var smtp = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP)); smtp.start();
        String password = UUID.randomUUID().toString();
        smtp.setUser("sender@example.test", "login", password); smtp.setUser("recipient@example.test", "recipient", UUID.randomUUID().toString());
        var registry = new ServerRegistry(root); int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { port = socket.getLocalPort(); }
        var registration = new ServerRegistration("sender", registry.configFile("sender"), registry.runDir("sender"), "127.0.0.1", port);
        new ConfigurationWriter(registration.configFile()).write(new ConfigurationDraft("sender", "", 993, ConnectionSecurity.SSL_TLS,
                "127.0.0.1", smtp.getSmtp().getPort(), ConnectionSecurity.NONE, "login", "sender@example.test", "", "", "", "", "", false));
        registry.write(registration);
        try (var manager = new EmbeddedMcpServerManager()) {
            manager.start(registration, password, "");
            try (var service = new SendingIdentityService(registry, () -> profile -> Optional.of(password), Map.of(), manager::sendingView,
                    new SmtpReadinessProbe(), Clock.systemUTC(), Duration.ofSeconds(5))) {
                var profile = service.inventory().profiles().getFirst(); var result = service.check("sender", "sender@example.test", profile.revision());
                assertEquals("READY", result.state(), result::toString); assertEquals("UNCONFIGURED", result.receivingState());
                assertEquals(0, smtp.getReceivedMessages().length); assertTrue(SendHistoryStore.forConfig(registration.configFile()).list().isEmpty());
            }
            // A separately requested synthetic fixture send verifies SMTP-only delivery does not attempt an IMAP copy.
            var configuration = new ConfigurationLoader(registration.configFile()).load("sender");
            var mail = new MailApplicationService(configuration, password);
            var sent = (SendEmailResult) mail.sendEmail(Map.of("to", List.of("recipient@example.test"), "subject", "Synthetic readiness fixture", "textBody", "Synthetic content"));
            assertEquals("not_configured", sent.sentCopyStatus()); assertEquals(1, smtp.getReceivedMessages().length);
            assertEquals(SendAttempt.CopyStatus.NOT_ATTEMPTED, SendHistoryStore.forConfig(registration.configFile()).list().getFirst().sentCopy());
            assertThrows(RuntimeException.class, () -> mail.listMailboxes(Map.of()));
        } finally { smtp.stop(); }
    }

    private MailConfiguration configuration(int port, String address, ConnectionSecurity security) {
        return new MailConfiguration("fixture", null, new MailEndpoint("127.0.0.1", port, security), "login", address, "", "", List.of(), "", "",
                MailLimits.DEFAULTS, root.resolve("profile.properties"), root.resolve("audit.log"), false);
    }

    /** Controlled SMTP peer records command names only; credential payloads never enter test diagnostics. */
    private static final class EnvelopeServer implements AutoCloseable {
        private final ServerSocket server; private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
        private final List<String> commands = new CopyOnWriteArrayList<>(); private final AtomicBoolean submission = new AtomicBoolean();
        private final String username, password; private final boolean authentication, senderAllowed; private volatile boolean closed;
        EnvelopeServer(String username, String password, boolean authentication, boolean senderAllowed) throws IOException {
            this.username = username; this.password = password; this.authentication = authentication; this.senderAllowed = senderAllowed;
            server = new ServerSocket(0, 2, InetAddress.getLoopbackAddress());
            threads.submit(() -> { while (!closed) try { Socket socket = server.accept(); threads.submit(() -> serve(socket)); } catch (IOException stopped) { if (!closed) throw new UncheckedIOException(stopped); } });
        }
        int port() { return server.getLocalPort(); }
        private void serve(Socket socket) {
            try (socket; var input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    var output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII))) {
                socket.setSoTimeout(5000); reply(output, "220 controlled fixture"); boolean authenticated = false; String line;
                while ((line = input.readLine()) != null) {
                    String verb = line.split(" ", 2)[0].toUpperCase(Locale.ROOT); commands.add(verb);
                    switch (verb) {
                        case "EHLO", "HELO" -> {
                            reply(output, "250-fixture"); if (authentication) reply(output, "250-AUTH PLAIN LOGIN"); reply(output, "250 SIZE 1000");
                        }
                        case "AUTH" -> {
                            String[] parts = line.split(" ", 3); String user, secret;
                            if (parts.length > 1 && parts[1].equalsIgnoreCase("PLAIN")) {
                                String encoded;
                                if (parts.length == 3) encoded = parts[2]; else { reply(output, "334 "); encoded = input.readLine(); }
                                String[] decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8).split("\\u0000", -1);
                                user = decoded[decoded.length - 2]; secret = decoded[decoded.length - 1];
                            } else {
                                reply(output, "334 VXNlcm5hbWU6"); user = new String(Base64.getDecoder().decode(input.readLine()), StandardCharsets.UTF_8);
                                reply(output, "334 UGFzc3dvcmQ6"); secret = new String(Base64.getDecoder().decode(input.readLine()), StandardCharsets.UTF_8);
                            }
                            authenticated = authentication && username.equals(user) && password.equals(secret);
                            reply(output, authenticated ? "235 authenticated" : "535 rejected");
                        }
                        case "MAIL" -> reply(output, authenticated && senderAllowed ? "250 sender accepted" : "550 sender rejected");
                        case "RSET" -> reply(output, "250 reset");
                        case "QUIT" -> { reply(output, "221 bye"); return; }
                        case "RCPT", "DATA" -> { submission.set(true); reply(output, "550 message submission forbidden"); }
                        default -> reply(output, "502 unsupported");
                    }
                }
            } catch (IOException | RuntimeException ignored) { /* Controlled disconnect/timeout never prints credentials or request data. */ }
        }
        private static void reply(BufferedWriter output, String value) throws IOException { output.write(value + "\r\n"); output.flush(); }
        @Override public void close() throws IOException { closed = true; server.close(); threads.shutdownNow(); }
    }
}
