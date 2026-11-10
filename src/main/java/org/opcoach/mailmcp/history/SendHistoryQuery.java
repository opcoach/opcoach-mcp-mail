package org.opcoach.mailmcp.history;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public record SendHistoryQuery(LocalDate since, LocalDate until, SendAttempt.Status status, int limit, Cursor before) {
    public static SendHistoryQuery parse(Map<String, Object> arguments) {
        LocalDate since = date(arguments, "since");
        LocalDate until = date(arguments, "until");
        if (since != null && until != null && since.isAfter(until)) {
            throw new IllegalArgumentException("since must be on or before until.");
        }
        String rawStatus = value(arguments, "status");
        SendAttempt.Status status = null;
        if (rawStatus != null) {
            try {
                status = SendAttempt.Status.valueOf(rawStatus.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("status must be accepted, failed or uncertain.");
            }
        }
        int limit;
        try {
            limit = Integer.parseInt(String.valueOf(arguments.getOrDefault("limit", 10)));
            if (limit < 1 || limit > 25) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("limit must be an integer between 1 and 25.");
        }
        return new SendHistoryQuery(since, until, status, limit, Cursor.parse(value(arguments, "cursor")));
    }

    public Page page(List<SendAttempt> attempts) {
        List<SendAttempt> matching = attempts.stream()
                .filter(this::matches)
                .limit(limit + 1L)
                .toList();
        if (matching.size() <= limit) {
            return new Page(matching, null);
        }
        SendAttempt last = matching.get(limit - 1);
        return new Page(matching.subList(0, limit), last.startedAt() + "|" + last.id());
    }

    private boolean matches(SendAttempt attempt) {
        LocalDate day = attempt.startedAt().atOffset(ZoneOffset.UTC).toLocalDate();
        return (status == null || status == attempt.status())
                && (since == null || !day.isBefore(since))
                && (until == null || !day.isAfter(until))
                && (before == null || before.isAfter(attempt));
    }

    private static LocalDate date(Map<String, Object> arguments, String key) {
        String value = value(arguments, key);
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(key + " must be an ISO date (yyyy-MM-dd).");
        }
    }

    private static String value(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        return value == null ? null : value.toString();
    }

    public record Page(List<SendAttempt> attempts, String nextCursor) {
    }

    public record Cursor(Instant startedAt, UUID id) {
        private static Cursor parse(String raw) {
            if (raw == null) {
                return null;
            }
            String[] parts = raw.split("\\|", -1);
            try {
                if (parts.length == 2) {
                    return new Cursor(Instant.parse(parts[0]), UUID.fromString(parts[1]));
                }
            } catch (DateTimeParseException | IllegalArgumentException ignored) {
                // A cursor is either a complete date and ID pair or invalid.
            }
            throw new IllegalArgumentException("Invalid history cursor.");
        }

        private boolean isAfter(SendAttempt attempt) {
            int compare = startedAt.compareTo(attempt.startedAt());
            return compare > 0 || (compare == 0 && id.compareTo(attempt.id()) > 0);
        }
    }
}
