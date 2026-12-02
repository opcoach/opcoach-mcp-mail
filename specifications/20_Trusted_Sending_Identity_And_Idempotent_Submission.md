<!-- OPCoach MCP Mail — Copyright (c) 2026 OPCoach. Initial author: olivier.prouvost@opcoach.com. Website: https://www.opcoach.com. Project: https://github.com/opcoach/opcoach-mcp-mail. Contributors: see project history. -->

# 20 — Trusted sending identity and idempotent submission

Accepted dependency of Platform 2.1.0 identity delivery, allocated to Mail 1.1.0 on 2026-12-02. Implementation issue: [#6](https://github.com/opcoach/opcoach-mcp-mail/issues/6). English is the reference contract.

## MAIL-020-001 — Authority and compatibility

Keep legacy `sendEmail` fields and the seven-argument `SendEmailCommand` constructor. An optional `sendingIdentity` object contains only `address`, `displayName`, optional `replyTo`, and `language`. It requires `idempotencyKey`; the two optional additions must be supplied together. A keyed request rejects unknown top-level and identity fields. Credentials and endpoint configuration remain exclusively in this product. The authenticated client owns its message preview/approval; these parameters never create approval or wider sender authority.

The exact normalized address must equal the selected profile's configured `from.address`, including a configured alias differing from its login. SMTP remains the final authority and may reject that alias. Reply-To defaults to that verified sender; another channel is rejected until an explicit verified override protocol exists. The display name is NFC text bounded to 200 Unicode scalar values and encoded as UTF-8 by Jakarta Mail. Supplementary characters do not halve that limit; malformed surrogate values are rejected. Reject control characters in identity, subject, recipients and attachment headers before connecting. Set the supplied valid BCP 47 `Content-Language`. The application composes its signed body before approval; this transport does not translate or append a signature.

## MAIL-020-002 — Durable submission and retry

An idempotency key is 16–128 ASCII identifier characters. A profile-scoped `.send-receipts` authority stores the exact key, SHA-256 of the normalized immutable command, status, message ID, HTML indicator, Sent-copy state and update time. It contains neither message content nor credentials. It is separate from removable manager-visible outgoing history. Files are private, atomically replaced and forced before SMTP; process-level file locks and in-process locks serialize claims. File corruption or unavailable persistence fails closed.

Before submission, persist `uncertain`. On SMTP acceptance, persist `accepted` before attempting the optional Sent copy. The same key and payload returns the existing accepted or uncertain receipt without submitting again, even after restart or deletion of outgoing history. A changed payload with that key is rejected. Only a definitively failed, non-accepted SMTP attempt may retry the same immutable message/key. Unknown outcomes require operator reconciliation before any potentially duplicate action; the current protocol intentionally offers no automatic reset or forced replay of uncertainty. A generated deterministic Message-ID is retained across retries.

Acceptance means only that SMTP accepted the message, never confirmation of recipient delivery. A copy failure cannot turn accepted SMTP into a retryable failure. A crash before SMTP remains conservatively uncertain; no exactly-once claim is made for an external SMTP system.

## MAIL-020-003 — Receipt query

`getSendReceipt` is a read-only MCP tool on the same authenticated profile, with exactly `{"idempotencyKey":"approved-message-0001"}`. It returns `not_found`, `uncertain`, `failed` or `accepted`, the key/hash, message ID, HTML flag, Sent-copy status and timestamp. It returns no mail body, credential, provider exception or unrelated profile inventory. A valid unknown key creates no submission. Existing `listSendAttempts` continues to expose the same authorized manager history independently.

## MAIL-020-004 — Verification

Use synthetic SMTP to inspect encoded From/Reply-To/Content-Language, configured aliases, attachments and legacy delivery. Verify unknown/forged headers and sender rejection, identical replay, different-message rejection, definitive-failure retry, accepted-copy interruption, profile isolation, and persistence across separate Java processes. Run the complete root Maven verification on patched Java 25. No real mailbox, release publication or deployment is required.
