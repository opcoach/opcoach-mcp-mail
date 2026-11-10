package org.opcoach.mailmcp.history;

import io.modelcontextprotocol.json.McpJsonDefaults;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SendHistoryStoreTest {
    @TempDir Path directory;

    @Test
    void persistsOnlyHistoryMetadataAndDoesNotRecreateDeletedAttempts() throws Exception {
        Path config = directory.resolve("one.properties");
        SendHistoryStore history = SendHistoryStore.forConfig(config);
        SendHistoryStore other = SendHistoryStore.forConfig(directory.resolve("two.properties"));
        assertEquals(0, history.count());

        SendAttempt attempt = history.begin(List.of("to@example.test"), "A subject");
        other.begin(List.of("other@example.test"), "Other profile");
        SendHistoryStore reopened = SendHistoryStore.forConfig(config);
        assertEquals(attempt, reopened.list().getFirst());
        assertEquals(SendAttempt.Status.UNCERTAIN, reopened.list().getFirst().status());

        SendAttempt accepted = attempt.outcome(SendAttempt.Status.ACCEPTED, "Accepted", null,
                SendAttempt.CopyStatus.FAILED, "<message@example.test>");
        history.complete(accepted);
        assertEquals(accepted, reopened.list().getFirst());
        String stored = Files.readString(directory.resolve("one.properties.send-history").resolve(attempt.id() + ".json"));
        assertTrue(stored.contains("to@example.test"));
        assertFalse(stored.contains("bcc"));
        assertFalse(stored.contains("textBody"));

        history.delete(attempt.id());
        history.complete(accepted);
        assertTrue(reopened.list().isEmpty());
        SendAttempt inProgress = history.begin(List.of(), "");
        history.purge();
        history.complete(inProgress);
        assertEquals(0, reopened.count());
        assertEquals(1, other.count());
    }

    @Test
    void pagesWithinInclusiveUtcDatesAndSurvivesDeletingTheCursorEntry() {
        SendAttempt newer = at("2026-11-10T23:59:59Z", SendAttempt.Status.FAILED);
        SendAttempt older = at("2026-11-10T00:00:00Z", SendAttempt.Status.FAILED);
        SendAttempt outside = at("2026-11-09T23:59:59Z", SendAttempt.Status.FAILED);
        SendAttempt accepted = at("2026-11-10T12:00:00Z", SendAttempt.Status.ACCEPTED);
        var filters = new java.util.HashMap<String, Object>(Map.of(
                "since", "2026-11-10", "until", "2026-11-10", "status", "failed", "limit", 1));
        var first = SendHistoryQuery.parse(filters).page(List.of(newer, accepted, older, outside));
        assertEquals(List.of(newer), first.attempts());
        assertNotNull(first.nextCursor());

        filters.put("cursor", first.nextCursor());
        var second = SendHistoryQuery.parse(filters).page(List.of(accepted, older, outside));
        assertEquals(List.of(older), second.attempts());
        assertNull(second.nextCursor());
        assertThrows(IllegalArgumentException.class, () -> SendHistoryQuery.parse(Map.of("cursor", "bad")));
        assertThrows(IllegalArgumentException.class, () -> SendHistoryQuery.parse(Map.of("limit", 26)));
    }

    @Test
    void boundsMetadataSoTheLargestPageFitsInAnMcpResponse() throws Exception {
        var history = SendHistoryStore.forConfig(directory.resolve("large.properties"));
        List<String> recipients = java.util.Collections.nCopies(7, "\"".repeat(300));
        String subject = "\"".repeat(300);
        for (int i = 0; i < 25; i++) {
            var attempt = history.begin(recipients, subject);
            history.complete(attempt.outcome(SendAttempt.Status.ACCEPTED, "Accepted by SMTP.", null,
                    SendAttempt.CopyStatus.SAVED, "\"".repeat(400)));
        }
        var page = SendHistoryQuery.parse(Map.of("limit", 25)).page(history.list());
        var first = page.attempts().getFirst();
        assertEquals(7, first.recipientCount());
        assertEquals(5, first.recipients().size());
        assertTrue(McpJsonDefaults.getMapper().writeValueAsBytes(Map.of("ok", true, "data", page)).length < 100_000);
        String unicode = SendAttempt.boundedText("\uD83E\uDDE0".repeat(250), 254);
        assertTrue(unicode.getBytes(StandardCharsets.UTF_8).length <= 254);
        assertFalse(unicode.contains("\uFFFD"));
    }

    private static SendAttempt at(String date, SendAttempt.Status status) {
        return new SendAttempt(UUID.randomUUID(), Instant.parse(date), List.of(), 0, "", status, "",
                null, SendAttempt.CopyStatus.NOT_ATTEMPTED, null);
    }
}
