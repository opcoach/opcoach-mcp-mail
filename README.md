# opcoach-mcp-mail

[![Security: local-first](https://img.shields.io/badge/security-local--first-2ea44f)](#security)
[![Java: 25+](https://img.shields.io/badge/java-25%2B-007396)](#requirements)
[![Build: Maven Wrapper](https://img.shields.io/badge/build-Maven%20Wrapper-c71a36)](#local-build)

Local-first MCP server for accessing a generic IMAP/SMTP mailbox from Codex, Claude Code Pro, Claude Desktop, or any MCP-compatible client.

The server does not depend on Gmail, Microsoft 365, or any proprietary OAuth flow. It runs on your machine or on a server you control. The email password is never sent to the AI model.

In a company, each collaborator installs the server on their own computer and configures their authorized mail accounts. There is no shared company-wide MCP Mail server or centralized store of collaborators' credentials.

Version **1.1.1** requires Java 25 and uses Maven coordinates `ai.opcoach:opcoach-mcp-mail:1.1.1` and Java packages under `ai.opcoach.mailmcp`. Existing profile locations, credential-store identifiers, environment variables, MCP tool names and the MCP registry ID `io.github.opcoach/opcoach-mcp-mail` remain unchanged. See [release notes](CHANGELOG.md).

![Web manager showing demo mailboxes with emoji profile names, email addresses, and mail checks](docs/images/manager-overview.jpg)

## Requirements

- An email account compatible with IMAP and SMTP
- An app password if your provider requires one
- Java JDK 25 or newer; use patched Eclipse Temurin 25.0.5.1+2 or a newer security-fixed build

Maven is not required: the repository includes the Maven Wrapper.

## Install Java On Windows

If `java -version` fails, install Eclipse Temurin JDK 25 with the Windows x64 MSI installer:

```text
https://api.adoptium.net/v3/installer/latest/25/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk
```

Install the JDK, not only the JRE. After installation, close and reopen the terminal, then check:

```cmd
java -version
javac -version
```

Both commands should report version 25 or newer.

### TLS Certificate Trust On Windows

When no custom Java truststore is configured, the application validates IMAP and SMTP certificates against both the JDK truststore and the trusted root certificates maintained by Windows. Certificate-chain validation and hostname verification remain enabled.

If `javax.net.ssl.trustStore` or `javax.net.ssl.trustStoreType` is set explicitly, that custom Java truststore remains authoritative and the Windows certificate store is not added automatically.

For an IONOS France mailbox, use the provider's published endpoints:

```text
IMAP: imap.ionos.fr, port 993, SSL/TLS
SMTP: smtp.ionos.fr, port 465, SSL/TLS
```

## Local Build

On Windows Command Prompt (do not use the git bash for these commands):

```cmd
git clone https://github.com/opcoach/opcoach-mcp-mail.git
cd opcoach-mcp-mail
./mvnw.cmd clean verify
./mvnw.cmd -DskipTests package
java -jar target\opcoach-mcp-mail.jar web-manager
```

On macOS or Linux:

```bash
git clone https://github.com/opcoach/opcoach-mcp-mail.git
cd opcoach-mcp-mail
./mvnw clean verify
./mvnw -DskipTests package
bin/web-manager
```

The standard build is non-interactive and uses only fake mail servers for tests.

## How To Update

Stop the running server first. In the terminal window where it is running, press `Ctrl+C`. If you cannot find that window, close the terminal window that started the server.

### Windows

Open the project folder in File Explorer. Click in the address bar, type `cmd`, then press Enter. A Command Prompt opens directly in the right folder.

Run:

```cmd
git pull
mvnw.cmd -DskipTests package
java -jar target\opcoach-mcp-mail.jar web-manager
```

Open the URL printed in the terminal. It looks like:

```text
http://127.0.0.1:18100/?token=temporary-token
```

In the web manager, enter the mailbox password if requested, then click `Save and start`. On Windows, the password is encrypted with DPAPI for the current Windows user and can be reused after restarting the manager. The encrypted file cannot be decrypted by another Windows account or on another machine.

The Windows-protected secrets are stored under:

```text
%USERPROFILE%\.opcoach-mcp-mail\windows-secrets\
```

The password is sent to the local PowerShell DPAPI operation through standard input. It is never placed in the process command line or in the profile configuration file.

On Windows, do not use the `bin\...` commands. They are macOS/Linux scripts.

### Start automatically after a Windows reboot

After building the JAR and saving the mailbox passwords once, run:

```cmd
windows\install-autostart.cmd
```

This installs a scheduled task named `OPCoach MCP Mail` for the current Windows user. After that user signs in, Windows starts the web manager in the background with every registered MCP endpoint. No administrator account and no open terminal window are required. The task restarts the application up to three times after a failure.

DPAPI passwords are tied to the Windows user, so the scheduled task deliberately runs after that same user signs in. It does not start before the Windows login screen.

To remove automatic startup:

```cmd
windows\uninstall-autostart.cmd
```

The scheduled task points to the current repository and `target\opcoach-mcp-mail.jar`. The repository must remain at the same location. After an update, rebuild the JAR normally; the scheduled task does not need to be reinstalled.

If the server is already running and you only need to recover the web manager URL, run:

```cmd
java -jar target\opcoach-mcp-mail.jar web-manager-url
```

### macOS Or Linux

Open a terminal in the project folder, then run:

```bash
git pull
./mvnw -DskipTests package
bin/web-manager
```

For a server that should restart all saved mailbox profiles at once:

```bash
bin/opcoach-mcp-mailer
```

If the server is already running and you only need to recover the web manager URL, run:

```bash
java -jar target/opcoach-mcp-mail.jar web-manager-url
```

## Web Manager

The web manager is the recommended local workflow. It starts a browser UI on `127.0.0.1` with a temporary token in the URL. It lets you create mailbox profiles, edit IMAP/SMTP settings, start or stop each local MCP endpoint, copy the MCP URL, and safely export or import profile settings.

The web manager and all MCP endpoints run in one Java process. Starting several mailbox profiles from the web manager does not create one JVM per mailbox.

Start it on macOS or Linux:

```bash
bin/web-manager
```

Start it on Windows after the build:

```cmd
java -jar target\opcoach-mcp-mail.jar web-manager
```

The printed URL looks like:

```text
http://127.0.0.1:18100/?token=temporary-token
```

If the web manager is already running and the terminal window was closed, print the current URL again with:

On Windows:

```cmd
java -jar target\opcoach-mcp-mail.jar web-manager-url
```

On macOS or Linux:

```bash
java -jar target/opcoach-mcp-mail.jar web-manager-url
```

The same URL is also saved locally in:

```text
~/.opcoach-mcp-mail/web-manager.url
```

Keep this URL local. Do not publish it on a public domain. It is intended for the current machine, or for a private SSH tunnel to a server you control.

### Stable browser bookmark on macOS

On a personal Mac, you can opt in to a stable URL. Run these commands once to create a private token (an existing token is preserved):

```bash
(
  umask 077
  mkdir -p "$HOME/.opcoach-mcp-mail"
  token_file="$HOME/.opcoach-mcp-mail/web-manager.bookmark-token"
  if [ ! -e "$token_file" ] && [ ! -L "$token_file" ]; then
    openssl rand -hex -out "$token_file" 24
  fi
)
```

Restart the web manager, then run `open "$(cat ~/.opcoach-mcp-mail/web-manager.url)"` and bookmark the page. The bookmark contains the access token: keep it private. Move `web-manager.bookmark-token` out of the configuration directory and restart the manager to invalidate the bookmark and return to per-start tokens.

In the web manager, use `Save and start` when a profile is ready, then `Copy MCP URL` to configure the AI client:

```text
http://127.0.0.1:8095/mcp
```

The `Mail check` column tests each profile in the background when the web manager opens and after a server starts. It checks the local MCP health endpoint when the server is running, verifies IMAP access, reads the message count from every configured incoming folder, and confirms that the configured incoming, Sent, and Trash folders exist.

In the **Server** settings, enter an optional **Profile name** such as `🧠 Ideas`. It appears in the manager's profile list. Leave it blank to display the **Profile ID**. Changing only the name keeps the same profile ID, saved password, and MCP URL.

Click the **Profile** column header to sort by name, ignoring leading emoji and whitespace while keeping them visible. Sorting remains case-insensitive; emoji-only names use the profile ID. Click again to reverse the order.

The **Email** column shows the configured IMAP username, which can differ from the sender address. It is available even when the MCP endpoint is stopped. Click the column header to sort by username.

The **History** button shows the number of local send attempts for each profile. Open it to sort the journal, show failed or uncertain attempts, or remove one entry or the entire profile history. It only tracks sends made through this MCP server; it does not read the Sent folder. Deleting history never deletes mailbox messages. See the [send history specification](docs/specifications/140-historique-envoi.md).

Import/export is intentionally non-secret. Exported files contain profile IDs and optional display names, local MCP ports, IMAP/SMTP hosts, security modes, usernames, sender identity, Reply-To, incoming folders, Sent folder, and Trash folder. They never contain mailbox passwords, vault passwords, bearer tokens, or stored local credentials. During import, profiles that already exist locally are unchecked by default; new profiles are checked by default. Imported profiles still require entering the mailbox password locally before use.

## Desktop Manager

The Swing desktop manager is kept temporarily while the web manager becomes the main UI.

The desktop manager lets you create mailbox profiles, edit IMAP/SMTP settings, start or stop each local MCP server, and copy the MCP URL to paste into Codex or another MCP client.

The left panel lists registered profiles with their local URL and running status. The right panel edits the selected profile: incoming mail, outgoing mail, identity, optional Reply-To address, local host, and local port. Use `Save and start` when the profile is ready, then `Copy URL` to configure the AI client.
When Reply-To is empty, sent emails do not include a `Reply-To` header.
The `Mail check` column validates the mailbox configuration in the background: MCP health when the server is running, IMAP access, message counts from the configured incoming folders, and existence of the configured incoming, Sent, and Trash folders. Port conflicts with other registered profiles are rejected before saving.

Main actions:

- `New`: create a new mailbox profile.
- `Save`: save the selected profile without starting it.
- `Start`: start the selected local MCP server.
- `Stop`: stop the selected local MCP server.
- `Start All` / `Stop All` (bottom left): start stopped servers or stop running servers across all registered profiles. The selected profile stays selected; failures are reported per profile without interrupting the remaining servers.
- `Delete`: stop the selected local MCP server if needed, then remove its local registration, configuration, and stored password when supported after confirmation.
- `Copy URL`: copy the local MCP endpoint.
- `Refresh`: reload server status.

At the end, copy the URL into Codex, for example:

```text
http://127.0.0.1:8095/mcp
```

In Codex, choose:

```text
Mode: HTTP streamable / HTTP diffusable
URL:  http://127.0.0.1:8095/mcp
Credentials: empty
Headers: empty
```

Do not configure Codex with the jar in this local workflow. The manager starts the jar; Codex only connects to the local HTTP URL.

## Multiple Mailboxes

Create one profile per mailbox in the web manager or desktop manager. Each profile can use a different local port:

```text
Mailbox 1 -> http://127.0.0.1:8095/mcp
Mailbox 2 -> http://127.0.0.1:8096/mcp
```

The manager keeps configuration and runtime files separate by profile under:

```text
~/.opcoach-mcp-mail/
```

It also registers each local HTTP server under:

```text
~/.opcoach-mcp-mail/servers/
```

After rebooting the machine, start the web manager and every registered MCP endpoint in one Java process with:

```bash
bin/opcoach-mcp-mailer
```

Passwords are not written to configuration files. On macOS, they are stored in the local keychain with the profile name. On Linux, they are stored in a local encrypted vault protected by a vault password. On Windows, they are encrypted with DPAPI for the current Windows user. On other platforms, use `MAIL_MCP_PASSWORD` temporarily.

### Multiple incoming folders in one profile

The `Incoming folders` field accepts one or more comma-separated IMAP folder names. Use the exact full names returned by `listMailboxes` or displayed under `Available folders` by the mail check:

```text
INBOX.error_opcoach,INBOX.warning_opcoach
```

Email aliases such as `error+error_opcoach` are delivery addresses, not necessarily IMAP folder names. For example, if the server reports `INBOX.error_opcoach`, configure that exact value.

When an MCP `searchMessages` call does not specify `mailbox`, the server searches every configured incoming folder, combines the results by received date, and applies the requested limit. Each result includes its `mailbox`, which must be reused with `getMessage`, `moveMessage`, or `deleteMessage`.

With several incoming folders, cursor pagination using `beforeUid` must also specify one `mailbox`, because IMAP UIDs are local to each folder.

## Headless Linux Server

Do not expose a public setup URL such as `mcp-mail.example.com` for entering mailbox passwords. On a headless server, keep the web manager bound to `127.0.0.1` and reach it through an SSH tunnel.

From your workstation, open a tunnel to the server:

```bash
ssh -L 18100:127.0.0.1:18100 user@contabo-server
```

In that SSH session, build the jar and start the web manager on the tunneled port:

```bash
cd $HOME/git/opcoach-mcp-mail
./mvnw -DskipTests package

bin/web-manager --port 18100 --no-open
```

On Linux, if `MAIL_MCP_VAULT_PASSWORD` is not set, the command asks:

```text
Linux vault password:
```

Enter the vault password once in this terminal session. The web manager uses it to save mailbox passwords and to run mail checks.

Then open the printed URL on your workstation:

```text
http://127.0.0.1:18100/?token=the-token-printed-by-the-command
```

On Linux, the web manager asks once for the vault password at startup when `MAIL_MCP_VAULT_PASSWORD` is not already set. This password protects the local encrypted vault:

```text
~/.opcoach-mcp-mail/secrets.enc
```

The vault stores mailbox passwords encrypted with AES-GCM. The encryption key is derived from the vault password with PBKDF2-HMAC-SHA256. The vault file is restricted to the local user when the filesystem supports POSIX permissions.

After saving a profile, use `Save and start` in the web manager. The profile form only asks for the mailbox password; the vault stays unlocked in memory for this web manager session. The generated MCP URL remains local to the server, for example `http://127.0.0.1:8096/mcp`.

Use the `Change vault password` button in the purple header only when you need to replace the Linux vault password. It re-encrypts the local vault and the new password must be used at the next server start.

If the encrypted vault exists, `bin/start-server` asks for the vault password and sends it to Java through standard input at startup. It is not put on the command line.

After rebooting the server, restart the web manager and every registered profile in one Java process with:

```bash
bin/opcoach-mcp-mailer
```

`bin/opcoach-mcp-mailer` asks once for the vault password when needed, starts the web manager, and starts all registered local MCP endpoints in that same process.

## Script Reference

Main local workflow:

```bash
bin/web-manager
```

Temporary desktop workflow:

```bash
bin/manager
```

Manual helpers:

```bash
bin/web-manager --port 18100
bin/setup-ui --profile default --port 18100
bin/manager
bin/start-server --profile default --port 8095
bin/opcoach-mcp-mailer
bin/stop-server
```

`bin/web-manager --start-registered --no-open` starts the web manager and every registered MCP endpoint in one Java process.

`bin/start-server` is kept for direct single-profile HTTP use. It runs one standalone HTTP server on `127.0.0.1:8095` by default. It writes the PID file and logs under `.run/`, and builds `target/opcoach-mcp-mail.jar` automatically if it is missing.

`bin/opcoach-mcp-mailer` is a convenience wrapper around `bin/web-manager --start-registered --no-open`. It stays in the foreground because the single Java process owns both the web manager and the registered MCP endpoints.

For a macOS LaunchAgent or other startup entry, use the absolute path to `bin/opcoach-mcp-mailer`. The old `bin/start-all` path still forwards to it for existing setups.

## Advanced Jar Usage

Direct stdio mode is useful for clients that launch MCP servers themselves:

```bash
java -jar target/opcoach-mcp-mail.jar --stdio
```

Direct HTTP mode:

```bash
java -jar target/opcoach-mcp-mail.jar --http --port 8095
```

Print the URL of an already running web manager:

```bash
java -jar target/opcoach-mcp-mail.jar web-manager-url
```

The HTTP server listens on `127.0.0.1` by default. If you listen on another interface, provide a token:

```bash
java -jar target/opcoach-mcp-mail.jar --http --host 0.0.0.0 --port 8095 --token "long-random-token"
```

For direct jar usage, the default non-secret configuration file is:

```text
~/.opcoach-mcp-mail/config.properties
```

The relevant folder properties are:

```properties
incoming.mailboxes=INBOX.error_opcoach,INBOX.warning_opcoach
sent.mailbox=INBOX.Sent
trash.mailbox=INBOX.Trash
```

`incoming.mailboxes` defaults to `INBOX` when absent, so existing profiles remain compatible.

The macOS keychain is supported for passwords. Linux uses the encrypted local vault. Windows uses DPAPI encryption tied to the current Windows user. On other platforms, use `MAIL_MCP_PASSWORD` temporarily.

## Codex HTTP Configuration

Example:

```text
Name: OPCoach MCP Mail
Mode: HTTP streamable / HTTP diffusable
URL:  http://127.0.0.1:8095/mcp
Bearer token environment variable: empty
Headers: empty
```

## Claude HTTP Configuration

Example:

```text
Name: OPCoach MCP Mail
Mode: HTTP streamable
URL:  http://127.0.0.1:8095/mcp
Authentication: none for localhost
```

## Exposed Tools

- `sendEmail`: sends a text or HTML email with base64 attachments, then attempts to copy it to Sent.
- `listSendAttempts`: reads this profile's local send history, newest first, with optional UTC date and outcome filters. Pass `nextCursor` to continue. SMTP acceptance does not prove delivery.
- `listMailboxes`: lists the available IMAP folders.
- `searchMessages`: searches messages with text filters, inclusive received-date range (`since`/`until`), `limit`, and `beforeUid` cursor paging. Without an explicit `mailbox`, it searches every configured incoming folder.
- `getMessage`: reads a specific message by UID.
- `getMessage` body selection: `bodyFormat` accepts `text`, `html`, or `both`. It overrides legacy `includeHtml`; without it, `includeHtml=false` (default) selects text and `true` selects both. Text uses native plain text or local HTML conversion when needed, preserving paragraphs, lists and table associations.
- `getAttachment`: retrieves a small attachment inline as base64. This is intentionally limited to avoid large JSON responses.
- `getAttachmentInfo`: lists attachment metadata for one message without downloading contents.
- `saveAttachment`: saves one attachment directly on the MCP server disk without returning its contents in JSON.
- `moveMessage`: moves a message by UID from one IMAP folder to another.
- `deleteMessage`: moves a message by UID to the configured trash folder.

Searches return metadata, snippets, mailbox, and UID only. Use `getMessage` to inspect one selected message before calling `moveMessage` or `deleteMessage`.
To page through a date range safely, call `searchMessages` again with `beforeUid` set to the last UID returned by the previous page.
Date filters use the IMAP received date. `until` is inclusive for the whole calendar day.
Attachments are never downloaded automatically. Use `getAttachmentInfo` first, then `saveAttachment` for selected invoices or documents.
Deletion is intentionally non-destructive by default: messages are moved to `trash.mailbox`, not permanently expunged.

### Message Body Formats And Limits

For readable text from an HTML-only notification, call `getMessage` with `bodyFormat: "text"`. To retrieve both representations:

```json
{
  "mailbox": "INBOX",
  "uid": "12345",
  "bodyFormat": "both",
  "maxBodyBytes": 12000,
  "maxHtmlBytes": 100000
}
```

Limits count UTF-8 bytes before JSON escaping. Text defaults to 12,000 bytes (maximum 100,000), HTML to 20,000 (maximum 500,000). Profile properties `limits.maxBodyBytes` and `limits.maxHtmlBytes` change these defaults, and explicit calls may request more up to the absolute ceilings. Invalid values return an error rather than being silently clamped.

HTML is converted in full **before** the text output limit; `maxHtmlBytes` only limits returned HTML. Conversion runs locally without JavaScript or external resource downloads. It recognizes explicit hidden content and basic embedded CSS hiding rules, rather than reproducing a browser's full CSS layout.

`bodyMetadata.textSource` reports `text/plain`, `html_conversion`, or null. `bodyMetadata.text` and `.html` report `requested`, `available`, `truncated`, `originalBytes`, `returnedBytes`, and `limitBytes`. Unrequested bodies have null availability/original size and an empty body string. No truncation marker is inserted and no UTF-8 character is split.

Source processing has a separate 10 MiB safety limit, configurable downward with `limits.maxSourceBytes`. A message with a reported MIME size above that limit, including its attachments, or excessive actual decoded reads/MIME structure returns `message_source_too_large` without a partial successful body. The serialized `getMessage` payload budget is 4,000,000 bytes; excess returns `response_too_large` rather than damaged JSON. See [specification 30](specifications/30_Message_Body_Formats_And_Limits.md).

### Local Attachment Export

`saveAttachment` writes files under a local attachment root and never returns the file contents to the AI client. The default root is:

```text
~/.opcoach-mcp-mail/attachments/<profile>/
```

The tool accepts an optional relative `directory` below that root, for example `invoices/2026-01`, and an optional `filename`.
Absolute paths, Windows drive paths, backslashes, and `..` escapes are rejected. Existing files are not overwritten; a numeric suffix is added automatically.

For server deployments or tests, the root directory can be changed before starting the MCP server:

```bash
export MAIL_MCP_ATTACHMENT_DIR=/srv/opcoach-mcp-mail/attachments
```

or with the Java property:

```bash
java -Dmail.mcp.attachmentDir=/srv/opcoach-mcp-mail/attachments -jar target/opcoach-mcp-mail.jar --http
```

## Logs

The logging configuration is bundled in the application jar. No external logging file is required. By default, logs are written to:

```text
~/.opcoach-mcp-mail/logs/opcoach-mcp-mail.log
```

The active log rotates every day and at 50 MB. Archives are Gzip-compressed, retained for at most 10 history periods, and capped at 450 MB in addition to the active file. The default level is `INFO`; `DEBUG` and `TRACE` are not enabled by default.

Server deployments can override the file or level without replacing the bundled configuration:

```bash
export MAIL_MCP_LOG_FILE=/srv/opcoach-mcp-mail/logs/opcoach-mcp-mail.log
export MAIL_MCP_LOG_LEVEL=INFO
```

Retention settings are maintained in `src/main/resources/logback.xml`.

## Security

- No permanent destructive action in v1: `deleteMessage` moves messages to the configured trash folder.
- No unlimited bulk reads.
- Email bodies and attachment contents are not written to audit logs.
- Saved attachments stay on the MCP server filesystem under the configured attachment root.
- An email read by the AI remains untrusted external data.
- The AI client should request confirmation before any real send, according to its context.

## License

MIT.

## Non-content sending readiness

The protected local manager exposes a versioned JSON inventory and readiness contract for integrators, described in [specification 10](specifications/10_Sending_Identity_Inventory_And_Readiness.md). `GET /api/v1/sending-identities` returns registered sender metadata without reading credentials or contacting mailboxes. `POST /api/v1/sending-identities/check` accepts exactly `profileId`, `address`, and `expectedRevision`. Both require the manager's existing private token; embedding adapters keep that token server-side.

A successful check verifies the configured TLS policy, SMTP authentication, acceptance of the exact configured sender envelope, and the currently loaded manager-owned MCP runtime generation. The check sends MAIL FROM then RSET/QUIT, and never RCPT TO or DATA. It creates no message, outgoing-send attempt, recipient contact, folder change, or message read. A forwarding address alone is not sender authority; configure an alias as the profile's sender and verify it explicitly. Results contain bounded reason/stage codes and opaque fingerprints, expire after five minutes, and do not authorize a subsequent send or guarantee delivery.

An explicitly sending-only profile uses `receiving.enabled=false`. The web and desktop managers retain this choice, and profile exports/imports preserve it. Such a profile can start and send without IMAP settings; receiving tools report that receiving is not configured and a successful send reports `sentCopyStatus=not_configured`. Existing profiles omit the new flag or use `true`, preserving their receiving and Sent-folder behavior. Readiness reports receiving separately and never connects to IMAP.

The inventory recognizes registered profiles with bad passwords, a locked vault or a stopped endpoint. A broken or unreadable registration makes absence uncertain. Required sending failures, unavailable/unknown runtime generation and unsupported verification cannot become a successful result. Credentials remain in this product's SecretStore/environment; inventory and check responses expose no password, credential reference, token, endpoint URL, host path or raw provider exception.


### Approved sender identity and safe retries

An authenticated `sendEmail` client can add `sendingIdentity: {address, displayName, replyTo, language}` and a stable `idempotencyKey`. The exact address must be the configured profile sender; Reply-To defaults to that address. The caller retains responsibility for trusted message composition and approval. The keyed result is a durable receipt (`accepted`, `failed` or `uncertain`), queryable with `getSendReceipt({idempotencyKey})`. Acceptance is SMTP acceptance, not delivery confirmation. Never regenerate a key after a timeout: query its receipt and reconcile uncertainty first. Removing outgoing history does not remove this duplicate-prevention authority. See [specification 20](specifications/20_Trusted_Sending_Identity_And_Idempotent_Submission.md) for the closed contract and compatibility.
