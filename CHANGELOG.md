# Changelog

## 1.1.1 — 2026-12-12

- Fix Profile column sorting in the Web Manager: ignore leading emoji and Unicode whitespace when comparing names, while keeping the original labels visible. Handle composed emoji, skin tones, flags, variation selectors and keycaps in both sort directions. Preserve ordinary numeric prefixes, punctuation, accents, embedded emoji and Email/URL ordering. Emoji-only labels use the profile ID; equal names use a deterministic profile-ID tie-break. [#9](https://github.com/opcoach/opcoach-mcp-mail/issues/9)
- Preserve existing profile files, credential stores and MCP tool contracts. Java 25 remains required.

## 1.1.0 — 2026-12-03

- Fix `getMessage` for HTML-only mail: convert the complete selected HTML into readable text before limiting output, preserving paragraphs, lists, tables, accents, amounts, currencies and references. No provider-specific behavior, JavaScript execution or external resource fetching.
- Add `bodyFormat` (`text`, `html`, `both`) and independent `maxHtmlBytes`, retaining legacy `includeHtml` selection when `bodyFormat` is absent. Defaults: text 12,000 UTF-8 bytes, HTML 20,000; ceilings: text 100,000, HTML 500,000. Invalid requests are rejected explicitly.
- Add body provenance, availability, UTF-8 sizes and truncation metadata. Remove in-content truncation markers from `getMessage`; keep serialized MCP results intact. Add a separate 10 MiB source safety budget and preserve advanced profile limits on manager saves. [#7](https://github.com/opcoach/opcoach-mcp-mail/issues/7)
- Track outgoing send attempts by profile, including failed and uncertain outcomes, with manager history and the read-only paginated `listSendAttempts` tool. [#2](https://github.com/opcoach/opcoach-mcp-mail/issues/2)
- Add protected non-content sending identity inventory and authenticated readiness probes. [#5](https://github.com/opcoach/opcoach-mcp-mail/issues/5)
- Preserve approved sender identity and add durable profile-scoped idempotent submission receipts and `getSendReceipt`. SMTP acceptance does not confirm delivery. [#6](https://github.com/opcoach/opcoach-mcp-mail/issues/6)
- Require patched Java 25 for builds and launchers. [#4](https://github.com/opcoach/opcoach-mcp-mail/issues/4)
- Migrate Java packages to `ai.opcoach.mailmcp` and Maven coordinates to `ai.opcoach:opcoach-mcp-mail:1.1.0`; direct Java consumers must update imports and coordinates. Existing local profiles, credentials, CLI/MCP tool names and MCP registry ID `io.github.opcoach/opcoach-mcp-mail` are preserved. [#3](https://github.com/opcoach/opcoach-mcp-mail/issues/3)
- Clarify company deployment: each collaborator installs and configures their own local server and mail access, without a shared company MCP server.
- Verify the executable shaded JAR with MCP initialization and a synthetic mailbox read over stdio after packaging. Publish the versioned executable JAR with its SHA-256 checksum.

## 1.0.0

Initial stable release. Its published tag and assets remain unchanged.
