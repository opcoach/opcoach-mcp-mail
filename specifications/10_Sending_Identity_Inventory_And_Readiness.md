# 10 — Sending identity inventory and readiness

## Scope and status

Accepted dependency of the BrainMotor Platform 2.1.0 identity/mail requirements, recorded in [Mail issue #5](https://github.com/opcoach/opcoach-mcp-mail/issues/5) and [Platform issue #253](https://github.com/opcoach/brainmotor-platform/issues/253). Target: the existing owner-accepted future Mail 1.1.0 milestone. Implementation and publication are separate facts. [Platform 330](https://github.com/opcoach/brainmotor-platform/blob/master/specifications/330_Embedded_MCP_Mail_Integration.md#mail-address-connection-control) defines the consuming UI, authorization and color semantics.

## SIR-010-001 — Owning authority and transport

The existing loopback manager and its token protect `GET /api/v1/sending-identities` and `POST /api/v1/sending-identities/check`. Authenticate before inventory or credential access. Profiles come only from the selected registered-profile authority; callers supply no path, URL, credentials or secret reference. Personal Platform integrations remain a separate authority and cannot be adopted by address matching. The manager owns credential resolution and all SMTP/IMAP operations.

The version 1 JSON inventory contains `schemaVersion`, `scope` (`INSTANCE_SHARED`), `complete`, an opaque `revision` and bounded `profiles`. Each profile contains opaque `profileId`, exact configured `addresses`, `enabled`, opaque `revision` and safe configuration/runtime state. A malformed registration/configuration makes completeness uncertain instead of proving that an address is absent. Password/vault problems do not remove an otherwise known configured address. A configured sender address can be an alias only when the SMTP sender-authority check passes; forwarding alone grants nothing. Multiple eligible profiles remain distinct and require client selection.

## SIR-010-002 — Sending proof without a message

The closed probe request contains `profileId`, `address` and `expectedRevision`. Select only the exact current registered profile and configured sender, preserving local-part semantics and normalizing the domain. Reject unknown keys, invalid types, controls, unsafe addresses, stale revisions and unsupported contract versions before network effects.

Check current enablement, usable credentials, the configured TLS policy, SMTP authentication and authority for the exact sender. A bounded SMTP transaction may issue MAIL FROM and then RSET/QUIT. Never issue RCPT TO or DATA, submit/enqueue mail, read messages, retrieve attachments, modify flags/folders or create outgoing-send history. Positive SMTP envelope acceptance plus the exact configured sender is the supported non-content sending-authority evidence; it does not prove recipient delivery, SPF/DKIM/DMARC or future availability.

Return safe bounded `state`, `reason`, `stage`, `existence`, required capability outcomes, optional receiving state, `checkedAt`, `expiresAt`, configuration `revision` and an opaque fingerprint. Required sending success yields READY only when the selected embedded runtime is current and usable; stopped, externally owned or unprovable runtime state remains explicit. A known wrong-password, locked-vault, TLS, SMTP or sender failure is DEGRADED. Disabled/out-of-scope identities are UNAVAILABLE. Unsupported or incomplete inspection cannot become READY or false absence.

Receiving is separate from sending. The probe never connects to IMAP or reads messages. Optional receiving is NOT_CHECKED or UNCONFIGURED. An explicitly SMTP-only profile can run and send without an IMAP prerequisite or an attempted Sent-folder copy; legacy full-mail profiles keep their current defaults and behavior.

## SIR-010-003 — Isolation, freshness and limits

Use bounded profile/file/body sizes, connect/read/overall deadlines, rate/concurrency limits and per-profile duplicate protection. A single broken profile must not prevent a healthy profile from being checked. Recheck current configuration and credential identity after network work; changed inputs never yield a stale READY result. Track the actual configuration/credential generation used by a manager-owned runtime so an old live endpoint cannot attest a new configuration. Never start, enable, provision, rotate or change a profile as part of a check.

Fingerprints are opaque and include current profile/configuration, credential identity, runtime generation and manager authority. No raw or guessable password digest, token, credential reference, endpoint/host path, provider exception or message data is exposed. Results expire after at most five minutes and never grant send permission or approval. Clients must verify current ownership/revision and refresh checks instead of treating a cached green result as authority.

## SIR-010-004 — Verification

Controlled SMTP tests prove authentication and sender acceptance/rejection and reject any RCPT/DATA attempt. Cover token enforcement, exact profile/address ownership, malformed/unknown inputs, unavailable/locked credentials, TLS/auth failures, changed configuration/credentials/runtime, concurrent probes and deadlines. Verify SMTP-only and legacy full-mail configuration/launch/send compatibility, no message reads, no outgoing history and no secret-bearing HTTP/log diagnostics. Run the complete root Java 25 verification. Consumers pin the exact compatible source/artifact; local verification does not imply publication.

## Version 1 profile enablement

Registered profiles belong to the selected manager authority. The initial manager has no independent persistent disabled-profile switch; a stopped endpoint is reported separately from profile existence. Integrators apply their own explicit shared-profile enablement policy before checking or binding an address. In particular, BrainMotor Platform must not adopt a personal connection or implicitly activate a profile merely because its address is found. The manager probe never changes this policy.
