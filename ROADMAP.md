# Roadmap

Verified GitHub inventory: 2026-12-02. Java 25 migration and release 1.1.0 accepted by the owner. The non-content sending-readiness dependency is allocated to this additive minor release for the accepted Platform 2.1.0 identity/mail lot. Every executable change requires an open issue under an accepted future release and its exact SemVer GitHub milestone and label.

## Product scope

The project is intentionally focused: provide a local-first MCP bridge for generic IMAP/SMTP mailboxes, with a desktop manager launched from a local Java build.

### Current Scope

- Configure one or more local mailbox profiles.
- Start and stop local HTTP MCP servers from the desktop manager.
- Send email through SMTP.
- List, search, and read IMAP messages.
- Retrieve attachments only when explicitly requested.
- Move messages between IMAP folders.
- Delete messages by moving them to the configured trash folder.
- Build and run locally with patched Java 25 LTS and the Maven Wrapper.

### Planned Improvements

- Improve mailbox search latency further with an optional local metadata cache.
- Add mark-as-read and mark-as-unread tools.
- Add safer bulk cleanup workflows with explicit review before moving messages.
- Add a Linux Secret Service backend for durable password storage.
- Add more MCP client configuration examples.
- Add a demo container with a fake mail server for workshops.

### Out Of Scope For Now

- Permanently expunging messages.
- Automatically downloading attachments during search.
- Proprietary Gmail or Microsoft OAuth flows.
- Cloud-hosted mailbox proxying.
- Remote HTTP exposure without an explicit bearer token.
- Self-contained Windows `.exe` distribution.

All future changes must preserve the privacy limits: no secrets in logs, bounded reads, no unbounded mailbox scans, and no automatic attachment retrieval.

## 1.1.0 — Accepted — Progress 2/3 (67%)

| Issue | Title | Status |
|---|---|---|
| [#4](https://github.com/opcoach/opcoach-mcp-mail/issues/4) | [Build] Require patched Java 25 LTS for builds and launchers | Open — Java 25 migration accepted on 2026-11-25 |
| [#5](https://github.com/opcoach/opcoach-mcp-mail/issues/5) | ~~[Mail readiness] Expose scoped non-content inventory and authenticated sending probes~~ | Closed — implemented and verified locally; 78 tests passed |
| [#6](https://github.com/opcoach/opcoach-mcp-mail/issues/6) | ~~[Mail delivery] Preserve trusted identity and reconcile idempotent submissions~~ | Closed — implemented locally; full clean verification: 85 tests passed |

## Unscheduled

| Issue | Title | Status |
|---|---|---|
| [#3](https://github.com/opcoach/opcoach-mcp-mail/issues/3) | [1.1.0] Migrate the Java namespace to ai.opcoach | Open — no milestone |
| [#2](https://github.com/opcoach/opcoach-mcp-mail/issues/2) | 1.1.0: Show outgoing mail attempts in the web manager and MCP | Open — no milestone |
