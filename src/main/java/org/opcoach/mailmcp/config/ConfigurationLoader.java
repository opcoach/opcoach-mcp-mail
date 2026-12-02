package org.opcoach.mailmcp.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

public final class ConfigurationLoader {

    private final Path configPath;

    public ConfigurationLoader(Path configPath) {
        this.configPath = configPath;
    }

    public static ConfigurationLoader defaultLoader() {
        return new ConfigurationLoader(ConfigurationPaths.defaultConfigPath());
    }

    public MailConfiguration load(String requestedProfile) {
        if (!Files.exists(configPath)) {
            throw new ConfigurationException("""
                    Missing configuration.
                    Run ./mvnw -Psetup clean verify to create a local profile.
                    The password is stored only when the platform supports local secret storage.
                    Expected file: %s
                    """.formatted(configPath.toAbsolutePath()));
        }

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(configPath)) {
            properties.load(input);
        } catch (IOException exception) {
            throw new ConfigurationException("Unable to read configuration: " + configPath, exception);
        }

        return load(properties, requestedProfile);
    }

    /** Parses the same already bounded property snapshot used for an optimistic administration revision. */
    MailConfiguration load(Properties properties, String requestedProfile) {
        String profile = value(properties, "profile", requestedProfile == null || requestedProfile.isBlank() ? "default" : requestedProfile);
        if (requestedProfile != null && !requestedProfile.isBlank() && !requestedProfile.equals(profile)) {
            throw new ConfigurationException("Requested profile " + requestedProfile + " differs from configured profile " + profile + ".");
        }

        boolean receivingEnabled = receivingEnabled(properties.getProperty("receiving.enabled", "true"));
        MailEndpoint imap = receivingEnabled ? endpoint(properties, "imap") : optionalImap(properties);
        MailEndpoint smtp = endpoint(properties, "smtp");
        MailLimits limits = MailLimits.from(properties);
        Path auditPath = Path.of(value(properties, "audit.path", ConfigurationPaths.defaultAuditPath(configPath).toString()));
        List<String> incomingMailboxes = MailConfiguration.parseMailboxes(
                value(properties, "incoming.mailboxes", value(properties, "inbox.mailbox", MailConfiguration.DEFAULT_INCOMING_MAILBOX)),
                MailConfiguration.DEFAULT_INCOMING_MAILBOX,
                "incoming.mailboxes"
        );
        String sentMailbox = receivingEnabled ? required(properties, "sent.mailbox") : value(properties, "sent.mailbox", "");
        String trashMailbox = value(properties, "trash.mailbox", "INBOX.Trash");

        return new MailConfiguration(
                profile,
                imap,
                smtp,
                required(properties, "username"),
                required(properties, "from.address"),
                value(properties, "from.name", ""),
                value(properties, "replyTo.address", ""),
                incomingMailboxes,
                sentMailbox,
                trashMailbox,
                limits,
                configPath,
                auditPath, receivingEnabled
        );
    }

    /** Missing legacy flags preserve full-mail operation; invalid flags never silently disable receiving. */
    static boolean receivingEnabled(String value) {
        if (!java.util.Set.of("true", "false").contains(value)) throw new ConfigurationException("Invalid receiving.enabled value.");
        return Boolean.parseBoolean(value);
    }

    /** Keeps complete dormant IMAP settings editable while allowing an actual SMTP-only configuration. */
    private static MailEndpoint optionalImap(Properties properties) {
        try { return endpoint(properties, "imap"); }
        catch (ConfigurationException ignored) { return null; }
    }

    private static MailEndpoint endpoint(Properties properties, String prefix) {
        return new MailEndpoint(
                required(properties, prefix + ".host"),
                port(properties, prefix + ".port"),
                ConnectionSecurity.parse(required(properties, prefix + ".security"), prefix + ".security")
        );
    }

    private static int port(Properties properties, String key) {
        String rawValue = required(properties, key);
        try {
            return Integer.parseInt(rawValue.trim());
        } catch (NumberFormatException exception) {
            throw new ConfigurationException("Invalid port for " + key + ": " + rawValue);
        }
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new ConfigurationException("Missing configuration field: " + key);
        }
        return value.trim();
    }

    private static String value(Properties properties, String key, String defaultValue) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return value.trim();
    }
}
