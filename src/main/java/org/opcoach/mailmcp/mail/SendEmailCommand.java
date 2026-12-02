package org.opcoach.mailmcp.mail;

import java.util.List;

public record SendEmailCommand(
        List<String> to,
        List<String> cc,
        List<String> bcc,
        String subject,
        String textBody,
        String htmlBody,
        List<AttachmentPayload> attachments,
        TrustedSendingIdentity sendingIdentity,
        String idempotencyKey
) {

    /** Retains the published seven-field constructor for existing clients. */
    public SendEmailCommand(List<String> to, List<String> cc, List<String> bcc, String subject, String textBody, String htmlBody, List<AttachmentPayload> attachments) {
        this(to, cc, bcc, subject, textBody, htmlBody, attachments, null, "");
    }

    public SendEmailCommand {
        idempotencyKey = idempotencyKey == null ? "" : idempotencyKey;
        if ((sendingIdentity != null) != !idempotencyKey.isEmpty() || !idempotencyKey.isEmpty() && !idempotencyKey.matches("[A-Za-z0-9][A-Za-z0-9._:-]{15,127}"))
            throw new IllegalArgumentException("Invalid idempotency key.");
        to = List.copyOf(to == null ? List.of() : to);
        cc = List.copyOf(cc == null ? List.of() : cc);
        bcc = List.copyOf(bcc == null ? List.of() : bcc);
        attachments = List.copyOf(attachments == null ? List.of() : attachments);
        if (to.isEmpty()) {
            throw new IllegalArgumentException("sendEmail requires at least one to recipient.");
        }
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("sendEmail requires a subject.");
        }
        if ((textBody == null || textBody.isBlank()) && (htmlBody == null || htmlBody.isBlank())) {
            throw new IllegalArgumentException("sendEmail requires textBody or htmlBody.");
        }
    }

    public boolean html() {
        return htmlBody != null && !htmlBody.isBlank();
    }

    public List<String> allRecipients() {
        java.util.ArrayList<String> recipients = new java.util.ArrayList<>();
        recipients.addAll(to);
        recipients.addAll(cc);
        recipients.addAll(bcc);
        return List.copyOf(recipients);
    }
}
