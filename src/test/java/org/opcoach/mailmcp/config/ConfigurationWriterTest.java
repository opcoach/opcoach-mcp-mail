package org.opcoach.mailmcp.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfigurationWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void writesOnlyNonSecretProperties() throws IOException {
        Path config = tempDir.resolve("config.properties");
        ConfigurationDraft draft = new ConfigurationDraft(
                "default",
                "imap.example.com",
                993,
                ConnectionSecurity.SSL_TLS,
                "smtp.example.com",
                465,
                ConnectionSecurity.SSL_TLS,
                "training@example.com",
                "training@example.com",
                "MCP Training",
                "",
                "INBOX,error+warning_opcoach",
                "INBOX.Sent",
                "INBOX.Trash"
        );

        new ConfigurationWriter(config).write(draft);

        // Settings outside the manager form must survive subsequent form saves.
        var properties = new java.util.Properties();
        try (var input = Files.newInputStream(config)) { properties.load(input); }
        properties.setProperty("limits.maxBodyBytes", "32000");
        properties.setProperty("limits.maxHtmlBytes", "150000");
        properties.setProperty("limits.maxSourceBytes", "1048576");
        try (var output = Files.newOutputStream(config)) { properties.store(output, "test"); }
        new ConfigurationWriter(config).write(draft);
        var reloaded = new java.util.Properties();
        try (var input = Files.newInputStream(config)) { reloaded.load(input); }
        assertEquals("32000", reloaded.getProperty("limits.maxBodyBytes"));
        assertEquals("150000", reloaded.getProperty("limits.maxHtmlBytes"));
        assertEquals("1048576", reloaded.getProperty("limits.maxSourceBytes"));

        String content = Files.readString(config);
        assertTrue(content.contains("imap.host=imap.example.com"));
        assertTrue(content.contains("incoming.mailboxes=INBOX,error+warning_opcoach"));
        assertTrue(content.contains("trash.mailbox=INBOX.Trash"));
        assertFalse(content.contains("replyTo.address"));
        assertFalse(content.toLowerCase().contains("password"));
        assertFalse(content.toLowerCase().contains("fake-password"));
    }

    @Test
    void writesReplyToAddressWhenConfigured() throws IOException {
        Path config = tempDir.resolve("config.properties");
        ConfigurationDraft draft = new ConfigurationDraft(
                "default",
                "imap.example.com",
                993,
                ConnectionSecurity.SSL_TLS,
                "smtp.example.com",
                465,
                ConnectionSecurity.SSL_TLS,
                "training@example.com",
                "training@example.com",
                "MCP Training",
                "reply@example.com",
                "INBOX",
                "INBOX.Sent",
                "INBOX.Trash"
        );

        new ConfigurationWriter(config).write(draft);

        assertTrue(Files.readString(config).contains("replyTo.address=reply@example.com"));
    }
}
