package org.opcoach.mailmcp.config;

import org.opcoach.mailmcp.history.SendAttempt;
import org.opcoach.mailmcp.history.SendHistoryStore;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

final class SendHistoryView {
    private static final int PAGE_SIZE = 25;
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")
            .withZone(ZoneOffset.UTC);
    private static final Map<String, Comparator<SendAttempt>> SORTS = Map.of(
            "date", Comparator.comparing(SendAttempt::startedAt).thenComparing(SendAttempt::id),
            "recipient", Comparator.comparing(SendHistoryView::recipients, String.CASE_INSENSITIVE_ORDER),
            "subject", Comparator.comparing(SendAttempt::subject, String.CASE_INSENSITIVE_ORDER),
            "status", Comparator.comparing(attempt -> attempt.status().value()));
    static final String HISTORY_ICON = icon("""
            <path d="M3 12a9 9 0 1 1 2.64 6.36L3 15m0 5v-5h5m4-7v4l2 2"/>
            """);
    private static final String TRASH_ICON = icon("""
            <path d="M3 6h18M8 6V4h8v2m3 0-1 14H6L5 6m5 4v6m4-6v6"/>
            """);
    private static final String CLOSE_ICON = icon("""
            <path d="m6 6 12 12M18 6 6 18"/>
            """);

    private final BiFunction<String, Map<String, String>, String> link;

    SendHistoryView(BiFunction<String, Map<String, String>, String> link) {
        this.link = link;
    }

    String render(ServerRegistration registration, List<SendAttempt> attempts, Map<String, String> query) {
        String sort = query.getOrDefault("sort", "date");
        if (!SORTS.containsKey(sort)) {
            sort = "date";
        }
        boolean descending = !"asc".equals(query.getOrDefault("dir", "desc"));
        boolean problems = "problems".equals(query.get("filter"));
        Comparator<SendAttempt> order = SORTS.get(sort);
        List<SendAttempt> matching = attempts.stream()
                .filter(attempt -> !problems || attempt.status() != SendAttempt.Status.ACCEPTED)
                .sorted((descending ? order.reversed() : order).thenComparing(SendHistoryStore.NEWEST_FIRST))
                .toList();
        int lastPage = Math.max(0, (matching.size() - 1) / PAGE_SIZE);
        int page = Math.clamp(pageNumber(query.get("page")), 0, lastPage);
        var state = new LinkedHashMap<>(Map.of("profile", registration.profile(), "sort", sort,
                "dir", descending ? "desc" : "asc", "filter", problems ? "problems" : "all", "page", Integer.toString(page)));
        int start = page * PAGE_SIZE;

        StringBuilder html = new StringBuilder("<section data-history-count=\"")
                .append(attempts.size()).append("\">");
        html.append("<div class=\"history-toolbar\"><strong>").append(escape(registration.label())).append("</strong>")
                .append("<div class=\"history-actions\">");
        html.append(navigation(changed(state, "filter", problems ? "all" : "problems", "page", "0"),
                problems ? "Show all attempts" : "Failures and uncertain", "button ghost"));
        html.append(deleteForm("/history/purge", state, "Clear this profile's send history",
                "<input type=\"hidden\" name=\"confirm\" value=\"purge\">", true, attempts.isEmpty()));
        html.append("</div></div>");
        if (matching.isEmpty()) {
            return html.append("<div class=\"empty\">")
                    .append(problems ? "No failed or uncertain attempts." : "No send attempts recorded.")
                    .append("</div></section>").toString();
        }

        html.append("<div class=\"history-scroll\"><table class=\"history-table\"><thead><tr>")
                .append(header(state, "date", "Date and time"))
                .append(header(state, "recipient", "To"))
                .append(header(state, "subject", "Subject"))
                .append(header(state, "status", "SMTP result"))
                .append("<th scope=\"col\"><span class=\"sr-only\">Actions</span></th></tr></thead><tbody>");
        for (SendAttempt attempt : matching.subList(start, Math.min(start + PAGE_SIZE, matching.size()))) {
            html.append("<tr><td><time datetime=\"").append(attempt.startedAt()).append("\">")
                    .append(UTC.format(attempt.startedAt())).append("</time></td><td>")
                    .append(escape(recipients(attempt))).append("</td><td>")
                    .append(escape(attempt.subject().isBlank() ? "Not available" : attempt.subject())).append("</td><td>");
            html.append("<details><summary><span class=\"badge ")
                    .append(switch (attempt.status()) {
                        case ACCEPTED -> "health-ok\">Accepted";
                        case FAILED -> "health-error\">Failed";
                        case UNCERTAIN -> "health-warn\">Uncertain";
                    })
                    .append("</span></summary><p>").append(escape(attempt.detail()));
            if (attempt.smtpCode() != null) {
                html.append(" (SMTP ").append(attempt.smtpCode()).append(")");
            }
            html.append("</p></details></td><td>")
                    .append(deleteForm("/history/delete", state, "Delete this history entry",
                            "<input type=\"hidden\" name=\"id\" value=\"" + attempt.id() + "\">", false, false))
                    .append("</td></tr>");
        }
        html.append("</tbody></table></div>");
        if (lastPage > 0) {
            html.append("<div class=\"history-toolbar history-pagination\"><span>Page ")
                    .append(page + 1).append(" of ").append(lastPage + 1).append("</span><div class=\"history-actions\">");
            if (page > 0) {
                html.append(navigation(changed(state, "page", Integer.toString(page - 1)), "Previous", "button ghost"));
            }
            if (page < lastPage) {
                html.append(navigation(changed(state, "page", Integer.toString(page + 1)), "Next", "button ghost"));
            }
            html.append("</div></div>");
        }
        return html.append("</section>").toString();
    }

    private String header(Map<String, String> state, String column, String label) {
        boolean active = column.equals(state.get("sort"));
        boolean ascending = "asc".equals(state.get("dir"));
        String direction = active && ascending ? "desc" : "asc";
        String marker = active ? (ascending ? " &#8593;" : " &#8595;") : "";
        return "<th scope=\"col\"" + (active ? " aria-sort=\"" + (ascending ? "ascending" : "descending") + "\"" : "")
                + ">" + navigation(changed(state, "sort", column, "dir", direction, "page", "0"), label + marker, "sort-link")
                + "</th>";
    }

    private String navigation(Map<String, String> state, String label, String style) {
        return "<a data-history-nav class=\"" + style + "\" href=\"" + escape(link.apply("/history", state))
                + "\">" + label + "</a>";
    }

    private String deleteForm(String path, Map<String, String> state, String label, String field, boolean purge, boolean disabled) {
        return "<form method=\"post\" action=\"" + escape(link.apply(path, state)) + "\"" + (purge ? " data-history-purge" : "")
                + ">" + field + "<button type=\"submit\" class=\"history-icon-button history-trash\" title=\""
                + escape(label) + "\" aria-label=\"" + escape(label) + "\"" + (disabled ? " disabled" : "")
                + ">" + TRASH_ICON + "</button></form>";
    }

    private static String recipients(SendAttempt attempt) {
        if (attempt.recipients().isEmpty()) {
            return "Not available";
        }
        int omitted = attempt.recipientCount() - attempt.recipients().size();
        return String.join(", ", attempt.recipients()) + (omitted > 0 ? " (+" + omitted + ")" : "");
    }

    private static int pageNumber(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static Map<String, String> changed(Map<String, String> state, String... values) {
        var result = new LinkedHashMap<>(state);
        for (int i = 0; i < values.length; i += 2) {
            result.put(values[i], values[i + 1]);
        }
        return result;
    }

    static String dialog() {
        return """
                <dialog id="send-history" aria-labelledby="send-history-title">
                  <div class="history-toolbar">
                    <h2 id="send-history-title">Send history</h2>
                    <button class="history-icon-button" type="button" data-history-close title="Close" aria-label="Close">%s</button>
                  </div>
                  <p id="history-error" class="notice error" role="alert" hidden></p>
                  <div id="history-content" aria-live="polite"></div>
                </dialog>
                """.formatted(CLOSE_ICON);
    }

    static final String STYLES = """
            .history-column { width:76px; text-align:center; }
            .history-icon-button { display:inline-flex; gap:6px; align-items:center; justify-content:center; min-width:34px;
                min-height:34px; padding:4px 7px; border:1px solid var(--border); border-radius:8px; background:white;
                color:var(--indigo); font:inherit; cursor:pointer; white-space:nowrap; }
            .history-icon-button:hover:not(:disabled) { background:#F3F0FA; }
            .history-icon-button:disabled { opacity:.45; cursor:not-allowed; }
            .history-trash { color:#A22F58; }
            #send-history { width:min(960px, calc(100% - 24px)); max-height:calc(100% - 24px);
                border:1px solid var(--border); border-radius:8px; color:var(--text); padding:20px; }
            #send-history::backdrop { background:rgba(37,37,42,.48); }
            #send-history h2 { margin:0; font-size:20px; }
            .history-toolbar, .history-actions { display:flex; align-items:center; gap:10px; flex-wrap:wrap; }
            .history-toolbar { justify-content:space-between; margin-bottom:12px; }
            .history-toolbar strong, .history-table td { overflow-wrap:anywhere; }
            .history-pagination { margin:12px 0 0; }
            .history-scroll { overflow:auto; max-height:min(55vh, 540px); }
            .history-table { min-width:590px; }
            .history-table th { position:sticky; top:0; background:white; }
            .history-table tbody tr { cursor:default; }
            .history-table time { white-space:nowrap; }
            .history-table summary { cursor:pointer; white-space:nowrap; }
            .history-table p { margin:6px 0 0; }
            .sr-only { position:absolute; width:1px; height:1px; padding:0; margin:-1px; overflow:hidden;
                clip-path:inset(50%); white-space:nowrap; border:0; }
            """;

    static final String SCRIPT = """
            <script>
              (() => {
                const dialog = document.getElementById('send-history');
                const servers = document.getElementById('servers-scroll');
                const content = document.getElementById('history-content');
                const error = document.getElementById('history-error');
                let profile = '';
                let busy = false;
                const load = async (url, options) => {
                  if (busy) return;
                  busy = true;
                  error.hidden = true;
                  content.setAttribute('aria-busy', 'true');
                  try {
                    const response = await fetch(url, options);
                    if (!response.ok) throw new Error(await response.text());
                    content.innerHTML = await response.text();
                    const count = content.querySelector('[data-history-count]').dataset.historyCount;
                    const opener = [...servers.querySelectorAll('[data-history-profile]')]
                      .find(button => button.dataset.historyProfile === profile);
                    if (opener) {
                      opener.querySelector('[data-history-badge]').textContent = count;
                      opener.setAttribute('aria-label', 'Send history (' + count + (count === '1' ? ' attempt)' : ' attempts)'));
                    }
                    for (const time of content.querySelectorAll('time[datetime]')) {
                      time.textContent = new Date(time.dateTime).toLocaleString();
                    }
                  } catch (failure) {
                    error.textContent = failure.message || 'Unable to load send history.';
                    error.hidden = false;
                  } finally {
                    content.removeAttribute('aria-busy');
                    busy = false;
                  }
                };
                servers.addEventListener('click', event => {
                  const button = event.target.closest('[data-history-url]');
                  if (!button) return;
                  event.stopPropagation();
                  if (busy) return;
                  profile = button.dataset.historyProfile;
                  content.textContent = 'Loading...';
                  dialog.showModal();
                  load(button.dataset.historyUrl);
                }, true);
                dialog.addEventListener('click', event => {
                  if (event.target.closest('[data-history-close]')) dialog.close();
                  const link = event.target.closest('[data-history-nav]');
                  if (!link) return;
                  event.preventDefault();
                  load(link.href);
                });
                dialog.addEventListener('submit', event => {
                  event.preventDefault();
                  if (busy) return;
                  const form = event.target;
                  if (form.hasAttribute('data-history-purge')
                      && !window.confirm('Clear all send history for this profile? Mailbox messages are not deleted.')) return;
                  load(form.action, { method: 'POST', body: new URLSearchParams(new FormData(form)) });
                });
              })();
            </script>
            """;

    private static String icon(String path) {
        return "<svg width=\"17\" height=\"17\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" "
                + "stroke-width=\"1.7\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\">" + path + "</svg>";
    }

    private static String escape(String value) {
        return WebManagerApplication.escape(value);
    }
}
