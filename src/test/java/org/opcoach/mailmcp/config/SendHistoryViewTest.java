package org.opcoach.mailmcp.config;

import org.junit.jupiter.api.Test;
import org.opcoach.mailmcp.history.SendAttempt;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SendHistoryViewTest {
    @Test
    void rendersSortableEscapedRowsAndOnlyConfirmsTheFullPurge() {
        var view = new SendHistoryView((path, state) -> path + "?profile=" + state.get("profile"));
        var profile = new ServerRegistration("example", Path.of("config"), Path.of("run"), "127.0.0.1", 8095, "One < two");
        SendAttempt accepted = entry("B accepted", SendAttempt.Status.ACCEPTED);
        SendAttempt failed = entry("Z failed <unsafe>", SendAttempt.Status.FAILED);
        SendAttempt uncertain = entry("A uncertain", SendAttempt.Status.UNCERTAIN);
        String html = view.render(profile, List.of(failed, accepted, uncertain),
                Map.of("sort", "subject", "dir", "asc", "filter", "problems"));

        assertTrue(html.contains("data-history-count=\"3\""));
        assertTrue(html.contains("aria-sort=\"ascending\""));
        assertTrue(html.contains("One &lt; two"));
        assertTrue(html.contains("Z failed &lt;unsafe&gt;"));
        assertTrue(html.indexOf("A uncertain") < html.indexOf("Z failed"));
        assertFalse(html.contains("B accepted"));
        assertFalse(html.contains("Sent copy"));
        assertTrue(html.contains("/history/delete?profile=example\""));
        assertTrue(html.contains("/history/purge?profile=example\" data-history-purge"));
    }

    private static SendAttempt entry(String subject, SendAttempt.Status status) {
        return new SendAttempt(UUID.randomUUID(), Instant.parse("2026-11-10T12:30:00Z"),
                List.of("reader@example.test"), 1, subject, status, "SMTP detail", null, SendAttempt.CopyStatus.UNKNOWN, null);
    }
}
