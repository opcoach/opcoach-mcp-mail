package org.opcoach.mailmcp.history;

import com.fasterxml.jackson.annotation.JsonValue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public record SendAttempt(
        UUID id, Instant startedAt, List<String> recipients, int recipientCount, String subject,
        Status status, String detail, Integer smtpCode, CopyStatus sentCopy, String messageId
) {
    public SendAttempt {
        recipients = List.copyOf(recipients);
    }

    public SendAttempt outcome(Status status, String detail, Integer smtpCode, CopyStatus sentCopy, String messageId) {
        return new SendAttempt(id, startedAt, recipients, recipientCount, subject, status, detail, smtpCode, sentCopy,
                messageId == null ? null : boundedText(messageId, 320));
    }

    static String boundedText(String value, int maxBytes) {
        String safe = value.codePoints().limit(maxBytes + 1L)
                .collect(StringBuilder::new, (buffer, codePoint) ->
                        buffer.appendCodePoint(Character.isISOControl(codePoint) ? ' ' : codePoint), StringBuilder::append)
                .toString();
        byte[] bytes = safe.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return safe;
        }
        int end = maxBytes - 3;
        while ((bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8) + "...";
    }

    public enum Status {
        ACCEPTED, FAILED, UNCERTAIN;

        @JsonValue
        public String value() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum CopyStatus {
        NOT_ATTEMPTED, UNKNOWN, SAVED, FAILED;

        @JsonValue
        public String value() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
