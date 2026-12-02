package org.opcoach.mailmcp.config;

public record ConfigurationDraft(
        String profile,
        String imapHost,
        int imapPort,
        ConnectionSecurity imapSecurity,
        String smtpHost,
        int smtpPort,
        ConnectionSecurity smtpSecurity,
        String username,
        String fromAddress,
        String fromName,
        String replyToAddress,
        String incomingMailboxes,
        String sentMailbox,
        String trashMailbox,
        boolean receivingEnabled
) {
    /** Preserves the existing full-mail constructor; receiving remains enabled by default. */
    public ConfigurationDraft(String profile, String imapHost, int imapPort, ConnectionSecurity imapSecurity, String smtpHost, int smtpPort, ConnectionSecurity smtpSecurity, String username, String fromAddress, String fromName, String replyToAddress, String incomingMailboxes, String sentMailbox, String trashMailbox) {
        this(profile, imapHost, imapPort, imapSecurity, smtpHost, smtpPort, smtpSecurity, username, fromAddress, fromName, replyToAddress, incomingMailboxes, sentMailbox, trashMailbox, true);
    }


    public ConfigurationDraft {
        require(profile, "profile");
        if (receivingEnabled) require(imapHost, "imap.host");
        else if (imapHost == null) imapHost = "";
        require(smtpHost, "smtp.host");
        require(username, "username");
        require(fromAddress, "from.address");
        if (receivingEnabled && (incomingMailboxes == null || incomingMailboxes.isBlank())) {
            incomingMailboxes = MailConfiguration.DEFAULT_INCOMING_MAILBOX;
        }
        if (receivingEnabled) MailConfiguration.parseMailboxes(incomingMailboxes, MailConfiguration.DEFAULT_INCOMING_MAILBOX, "incoming.mailboxes");
        else if (incomingMailboxes == null) incomingMailboxes = "";
        if (receivingEnabled) require(sentMailbox, "sent.mailbox");
        else if (sentMailbox == null) sentMailbox = "";
        if (receivingEnabled) require(trashMailbox, "trash.mailbox");
        else if (trashMailbox == null) trashMailbox = "";
        if (receivingEnabled && (imapPort < 1 || imapPort > 65535)) {
            throw new ConfigurationException("Invalid IMAP port: " + imapPort);
        }
        if (smtpPort < 1 || smtpPort > 65535) {
            throw new ConfigurationException("Invalid SMTP port: " + smtpPort);
        }
    }

    private static void require(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ConfigurationException("Missing required field: " + field);
        }
    }
}
