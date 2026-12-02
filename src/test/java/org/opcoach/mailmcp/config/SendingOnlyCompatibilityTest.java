/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Verifies legacy default behavior and the actual web form/save/import entry points for SMTP-only profiles. */
class SendingOnlyCompatibilityTest {
    @TempDir Path root;

    /** The old constructor and missing flag keep full-mail validation; opt-out must be explicit and typed. */
    @Test void preservesDefaultFullMailAndRejectsAnInvalidOptOut() throws Exception {
        assertThrows(ConfigurationException.class, () -> new ConfigurationDraft("profile", "", 993, ConnectionSecurity.SSL_TLS,
                "smtp.example.test", 465, ConnectionSecurity.SSL_TLS, "login", "sender@example.test", "", "", "INBOX", "Sent", "Trash"));
        var registry = new ServerRegistry(root); SendingIdentityServiceTest.register(registry, "sender", "sender@example.test");
        Path config = registry.configFile("sender"); String source = Files.readString(config);
        Files.writeString(config, source.replace("receiving.enabled=false", "receiving.enabled=invalid"));
        assertThrows(ConfigurationException.class, () -> new ConfigurationLoader(config).load("sender"));
        Files.writeString(config, source.replace("receiving.enabled=false", "receiving.enabled=true"));
        assertThrows(ConfigurationException.class, () -> new ConfigurationLoader(config).load("sender"));
    }

    /** Rendering/importing a disabled receiver is null-safe and never silently re-enables it. */
    @Test void rendersAndReimportsSendingOnlyProfilesWithoutFakeImapFields() throws Exception {
        var registry = new ServerRegistry(root); var registration = SendingIdentityServiceTest.register(registry, "sender", "sender@example.test");
        var configuration = new ConfigurationLoader(registration.configFile()).load("sender");
        Class<?> formType = Arrays.stream(WebManagerApplication.class.getDeclaredClasses()).filter(type -> type.getSimpleName().equals("ProfileForm")).findFirst().orElseThrow();
        Method from = formType.getDeclaredMethod("from", ServerRegistration.class, MailConfiguration.class, boolean.class); from.setAccessible(true);
        Object form = from.invoke(null, registration, configuration, false);
        var constructor = WebManagerApplication.class.getDeclaredConstructor(char[].class); constructor.setAccessible(true);
        Object manager = constructor.newInstance((Object) new char[0]);
        Method render = WebManagerApplication.class.getDeclaredMethod("profileForm", formType); render.setAccessible(true);
        String html = (String) render.invoke(manager, form);
        assertTrue(html.contains("Enable receiving (IMAP)")); assertTrue(html.contains("name=\"receivingEnabled\""));
        assertTrue(html.contains("this.form.elements[name].required=this.checked"));
        var values = new LinkedHashMap<String, String>();
        values.put("profile.0.profile", "sender"); values.put("profile.0.mcpPort", "8095"); values.put("profile.0.imapHost", ""); values.put("profile.0.imapPort", "993");
        values.put("profile.0.imapSecurity", "ssl_tls"); values.put("profile.0.smtpHost", "127.0.0.1"); values.put("profile.0.smtpPort", "2525"); values.put("profile.0.smtpSecurity", "none");
        values.put("profile.0.username", "private-login"); values.put("profile.0.fromAddress", "sender@example.test"); values.put("profile.0.receivingEnabled", "false");
        Method imported = WebManagerApplication.class.getDeclaredMethod("snapshotFromImportForm", Map.class, int.class); imported.setAccessible(true);
        var snapshot = (ProfileTransfer.ProfileSnapshot) imported.invoke(manager, values, 0);
        assertFalse(snapshot.receivingEnabled()); assertFalse(snapshot.draft().receivingEnabled());
    }
}
