# Roadmap

Profile-name sorting correction requested on 2026-12-11 for patch release 1.1.1. The owner requested implementation, a local commit and a local restart only; publication is pending.

Release 1.1.0 delivery accepted by the owner on 2026-12-03, including body extraction and namespace migration. The non-content sending-readiness dependency is allocated to this additive minor release for the accepted Platform 2.1.0 identity/mail lot. Every executable change requires an issue under an accepted release and its exact SemVer GitHub milestone and label.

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

## 1.1.1 — Pending publication — Progress 0/1 (0%)

| Issue | Title | Status |
|---|---|---|
| [#9](https://github.com/opcoach/opcoach-mcp-mail/issues/9) | Ignore leading emoji when sorting the Profile column | Open — implemented and verified locally (120 tests); publication pending |

## 1.1.0 — Implemented — Progress 6/6 (100%)

| Issue | Title | Status |
|---|---|---|
| [#2](https://github.com/opcoach/opcoach-mcp-mail/issues/2) | Show outgoing mail attempts in the web manager and MCP | Implemented — included in 1.1.0 |
| [#3](https://github.com/opcoach/opcoach-mcp-mail/issues/3) | Migrate the Java namespace to ai.opcoach | Implemented — profiles and credentials preserved |
| [#4](https://github.com/opcoach/opcoach-mcp-mail/issues/4) | [Build] Require patched Java 25 LTS for builds and launchers | Implemented — included in 1.1.0 |
| [#5](https://github.com/opcoach/opcoach-mcp-mail/issues/5) | ~~[Mail readiness] Expose scoped non-content inventory and authenticated sending probes~~ | Closed — implemented and verified locally; 78 tests passed |
| [#6](https://github.com/opcoach/opcoach-mcp-mail/issues/6) | ~~[Mail delivery] Preserve trusted identity and reconcile idempotent submissions~~ | Closed — implemented locally; full clean verification: 85 tests passed |
| [#7](https://github.com/opcoach/opcoach-mcp-mail/issues/7) | Message body formats, readable HTML and independent UTF-8 limits | Implemented — specification 30 and regression tests |
