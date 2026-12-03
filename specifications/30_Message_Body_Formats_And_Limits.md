<!-- OPCoach MCP Mail — Copyright (c) 2026 OPCoach. Initial author: olivier.prouvost@opcoach.com. Website: https://www.opcoach.com. Project: https://github.com/opcoach/opcoach-mcp-mail. Contributors: see project history. -->

# 30 — Message body formats and limits

Accepted for Mail 1.1.0 on 2026-12-03. Implementation issue: [#7](https://github.com/opcoach/opcoach-mcp-mail/issues/7). English is the reference contract.

## MAIL-030-001 — Format selection and compatibility

`getMessage` keeps its existing fields and accepts optional `bodyFormat` (`text`, `html`, `both`) and `maxHtmlBytes`. An explicit `bodyFormat` overrides `includeHtml`. When absent, `includeHtml` defaults to false and selects text only; true selects both. Legacy text requests benefit from HTML conversion when native text is unavailable. Keep the existing `textBody` and `htmlBody` response keys, using an empty string for an unrequested or unavailable body; metadata distinguishes these cases. HTML requests do not synthesize HTML from plain text. Preserve envelope fields, attachment identifiers and profile isolation.

Optional values must have their documented JSON types. Reject unknown formats, nulls, non-integral sizes, zero, negative and over-ceiling sizes with an explicit `invalid_request` error naming the parameter. Do not silently clamp. Validate supplied limits even when their corresponding format is not requested.

## MAIL-030-002 — Independent output budgets

All body lengths and limits count UTF-8 bytes of the decoded, returned string before JSON escaping. Text defaults to 12,000 bytes with an absolute ceiling of 100,000; HTML defaults to 20,000 bytes with an absolute ceiling of 500,000. Existing profile properties `limits.maxBodyBytes` and `limits.maxHtmlBytes` select defaults within these ceilings, not an additional hidden per-call ceiling. Preserve these settings when saving a profile in the manager. The two request limits apply independently and never limit the HTML input used for text conversion.

Apply output limitation exactly once, preserving Unicode code points. Never append a truncation marker to the body. `bodyMetadata.text` and `bodyMetadata.html` each contain `requested`, `available`, `truncated`, `originalBytes`, `returnedBytes`, and `limitBytes`. For unrequested bodies, `available` and `originalBytes` are null, `returnedBytes` is zero and `truncated` is false. For requested but absent bodies, `available` is false and both lengths are zero. `bodyMetadata.textSource` is `text/plain`, `html_conversion`, or null.

The MCP textual JSON and `structuredContent` must describe the same intact payload. `getMessage` has a 4,000,000-byte serialized payload budget, accounting for JSON escaping and metadata; other tools retain their existing budgets. If a payload exceeds its budget, return a structured `response_too_large` error instead of slicing JSON or silently changing body limits.

## MAIL-030-003 — MIME and readable text

Decode MIME transfer encodings and declared character sets before selecting bodies. A native `text/plain` part is exploitable when correctly decoded and nonempty after Unicode whitespace normalization; do not make a semantic quality assessment or replace valid plain text because HTML looks richer. For `multipart/alternative`, select one representation of each format without duplicating alternatives. For mixed body segments, preserve order and use native text or HTML conversion for each segment. Attachments remain metadata only and keep their stable identifiers.

When text is requested and native text is unusable, convert the complete selected HTML before applying the text output limit. Use jsoup locally on decoded input, with a structural formatter rather than tag removal by regular expression or a flat `.text()` call. Retain paragraphs, headings, line breaks and list items; separate table cells and rows so labels remain associated with values. Decode entities, preserve accents, amounts, currencies and references, normalize excessive spaces and blank lines. Exclude comments, scripts, styles, document head, templates and non-visible content. Recognize `hidden`, inline `display:none` / `visibility:hidden` / `visibility:collapse`, and simple embedded CSS selector rules with those declarations. No JavaScript, external stylesheet, image or other remote resource is executed or fetched. This is deterministic text extraction, not a browser's full CSS cascade or layout engine.

Malformed charsets or undecodable body bytes return an explicit mail error rather than replacement text presented as complete. Missing plain-text charset follows MIME's US-ASCII default; HTML without a charset uses local BOM/meta detection and UTF-8 fallback. Keep raw decoded HTML for `htmlBody`, independently of the cleaned DOM used for text.

## MAIL-030-004 — Source safety

`limits.maxSourceBytes` defaults to 10 MiB (10,485,760 bytes), is configurable downward, and cannot exceed 10 MiB. It is not a request parameter. Reject a message whose reported MIME size exceeds this budget, even if its body is short; a large attachment can therefore cause `getMessage` to fail. Independently enforce a cumulative bound on the actual decoded textual and encapsulated-message bytes read, including when IMAP reports an unknown or inaccurate size. Encapsulated messages are bounded before materialization; their nested decoded reads also consume the processing budget. Enforce bounded MIME depth and part counts. Do not download attachment contents merely to extract bodies. Source or structural safety exhaustion returns `message_source_too_large` and no partial successful body. Output truncation metadata only describes a fully extracted body subsequently limited for return.

## MAIL-030-005 — Verification and release

Use synthetic plain, HTML-only, multipart alternative/mixed/related, encoded MIME and non-UTF-8 fixtures. Include more than 20,000 HTML bytes of styles and layout before short payment text, with accents, entities, currency, amount and reference assertions. Cover all three formats and their precedence over legacy `includeHtml`; independent limits; missing and blank bodies; exact UTF-8 boundaries and supplementary characters; invalid inputs; metadata; unknown/inaccurate source sizes and safety errors; intact MCP JSON beyond 100,000 bytes; unchanged searches and attachment tools; persistence of profile limits. Run the complete root Maven verification before the namespace migration and again before publishing 1.1.0.
