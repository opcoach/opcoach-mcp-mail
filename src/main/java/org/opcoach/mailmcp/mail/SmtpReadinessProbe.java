/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.mail;

import jakarta.mail.*;
import org.eclipse.angus.mail.smtp.SMTPTransport;
import org.opcoach.mailmcp.config.*;
import java.util.*;

/** Authenticates and tests only the sender envelope, never a recipient or message. */
public final class SmtpReadinessProbe implements SendingIdentityService.Probe {
    /** Uses the configured TLS policy and bounded socket deadlines, then RSET/QUIT before any submission. */
    @Override public SendingIdentityService.SmtpResult check(MailConfiguration configuration, String password, String address) {
        String protocol = JakartaMailSessions.smtpProtocol(configuration.smtp());
        Properties properties = JakartaMailSessions.smtpProperties(configuration.smtp());
        for (String timeout : List.of("connectiontimeout", "timeout", "writetimeout")) properties.setProperty("mail." + protocol + "." + timeout, "2500");
        Session session = Session.getInstance(properties); session.setDebug(false);
        Transport transport = null; String stage = "SMTP";
        var capabilities = new LinkedHashMap<String, String>();
        capabilities.put("tls", configuration.smtp().security() == ConnectionSecurity.NONE ? "NOT_REQUIRED" : "UNKNOWN");
        capabilities.put("smtp", "UNKNOWN"); capabilities.put("authentication", "UNKNOWN"); capabilities.put("senderAuthority", "UNKNOWN");
        try {
            if (!SendingIdentityAddress.normalize(configuration.fromAddress()).equals(SendingIdentityAddress.normalize(address))) {
                return new SendingIdentityService.SmtpResult(false, "SENDER_NOT_AUTHORIZED", "SENDER_AUTHORITY", capabilities);
            }
            transport = session.getTransport(protocol);
            transport.connect(configuration.smtp().host(), configuration.smtp().port(), configuration.username(), password);
            capabilities.put("smtp", "PASSED");
            if (configuration.smtp().security() != ConnectionSecurity.NONE) capabilities.put("tls", "PASSED");
            if (!(transport instanceof SMTPTransport smtp)) return new SendingIdentityService.SmtpResult(false, "VERIFICATION_UNSUPPORTED", "AUTHENTICATION", capabilities);
            // Some relays accept a TCP connection without AUTH despite the requested auth property.
            if (smtp.getLastReturnCode() != 235) return new SendingIdentityService.SmtpResult(false, "VERIFICATION_UNSUPPORTED", "AUTHENTICATION", capabilities);
            capabilities.put("authentication", "PASSED");
            stage = "SENDER_AUTHORITY";
            smtp.issueCommand("MAIL FROM:<" + SendingIdentityAddress.normalize(address) + ">", 250);
            capabilities.put("senderAuthority", "PASSED"); stage = "SMTP";
            smtp.issueCommand("RSET", 250);
            return new SendingIdentityService.SmtpResult(true, "SMTP_VERIFIED", "SMTP", capabilities);
        } catch (AuthenticationFailedException rejected) {
            capabilities.put("smtp", "PASSED"); capabilities.put("authentication", "FAILED");
            if (configuration.smtp().security() != ConnectionSecurity.NONE) capabilities.put("tls", "PASSED");
            return new SendingIdentityService.SmtpResult(false, "AUTHENTICATION_FAILED", "AUTHENTICATION", capabilities);
        } catch (MessagingException | RuntimeException failed) {
            boolean tls = false;
            for (Throwable cause = failed; cause != null; cause = cause.getCause()) {
                if (cause instanceof javax.net.ssl.SSLException || cause.getMessage() != null && cause.getMessage().toUpperCase(Locale.ROOT).contains("STARTTLS")) { tls = true; break; }
            }
            if (tls) capabilities.put("tls", "FAILED");
            else if (stage.equals("SENDER_AUTHORITY")) capabilities.put("senderAuthority", "FAILED");
            String reason = tls ? "TLS_FAILED" : stage.equals("SENDER_AUTHORITY") ? "SENDER_NOT_AUTHORIZED" : "SMTP_UNAVAILABLE";
            String failedStage = tls ? "TLS" : stage;
            return new SendingIdentityService.SmtpResult(false, reason, failedStage, capabilities);
        } finally {
            if (transport != null) try { transport.close(); } catch (MessagingException | RuntimeException ignored) { /* No message exists to reconcile. */ }
        }
    }
}
