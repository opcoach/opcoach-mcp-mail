package org.opcoach.mailmcp.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class McpToolSchemas {

    private McpToolSchemas() {
    }

    public static Map<String, Object> sendEmail() {
        Map<String, Object> attachment = object(
                props(
                        entry("filename", string("Filename sent to the recipient.")),
                        entry("contentType", string("Attachment MIME type.")),
                        entry("contentBase64", string("Base64 attachment content."))
                ),
                List.of("filename", "contentBase64")
        );

        return object(
                props(
                        entry("to", array("Primary recipients.", string("Email address."))),
                        entry("cc", array("Carbon-copy recipients.", string("Email address."))),
                        entry("bcc", array("Blind carbon-copy recipients.", string("Email address."))),
                        entry("sendingIdentity", object(props(
                                entry("address", string("Exact configured profile sender.")),
                                entry("displayName", string("Approved UTF-8 sender display name.")),
                                entry("replyTo", string("Verified reply channel; defaults to the sending address.")),
                                entry("language", string("Effective BCP 47 communication language."))), List.of("address", "displayName", "language"))),
                        entry("idempotencyKey", string("Stable approved message key; required with sendingIdentity. Never regenerate it on retry.")),
                        entry("subject", string("Message subject.")),
                        entry("textBody", string("Plain-text message body.")),
                        entry("htmlBody", string("HTML message body.")),
                        entry("attachments", array("Explicit base64 attachments.", attachment))
                ),
                List.of("to", "subject")
        );
    }

    public static Map<String, Object> getSendReceipt() {
        return object(props(entry("idempotencyKey", string("Exact stable message key."))), List.of("idempotencyKey"));
    }

    public static Map<String, Object> listMailboxes() {
        return object(
                props(entry("includeSpecialUse", bool("Include IMAP special-use attributes when available."))),
                List.of()
        );
    }

    public static Map<String, Object> listSendAttempts() {
        Map<String, Object> status = string("SMTP outcome. Accepted does not mean delivered.");
        status.put("enum", List.of("accepted", "failed", "uncertain"));
        return object(props(
                entry("since", date("Inclusive first UTC date of the attempt.")),
                entry("until", date("Inclusive last UTC date of the attempt.")),
                entry("status", status),
                entry("limit", integer("Maximum number of attempts in the page.", 1, 25, 10)),
                entry("cursor", string("Pass the nextCursor from the preceding page with the same filters."))
        ), List.of());
    }

    public static Map<String, Object> searchMessages() {
        return object(
                props(
                        entry("mailbox", string("IMAP folder to query. When omitted, the profile's configured incoming folder(s) are searched, or the configured Sent folder when only toContains is provided.")),
                        entry("fromContains", string("Partial sender filter.")),
                        entry("toContains", string("Partial recipient filter. Use this to find recent messages sent to an email address or person.")),
                        entry("subjectContains", string("Partial subject filter.")),
                        entry("since", date("Inclusive minimum received date in ISO yyyy-MM-dd format.")),
                        entry("until", date("Inclusive maximum received date in ISO yyyy-MM-dd format.")),
                        entry("unreadOnly", bool("Limit to unread messages.", false)),
                        entry("limit", integer("Maximum number of returned messages.", 1, 25, 10)),
                        entry("beforeUid", string("Return only messages with an IMAP UID lower than this value. Use the last UID from the previous page to continue safely."))
                ),
                List.of()
        );
    }

    public static Map<String, Object> getMessage() {
        Map<String, Object> bodyFormat = string("Returned body format. Overrides includeHtml when supplied; otherwise includeHtml=false selects text and true selects both.");
        bodyFormat.put("enum", List.of("text", "html", "both"));
        return object(
                props(
                        entry("mailbox", string("IMAP folder containing the message. Use the mailbox returned by searchMessages when available; otherwise the profile's first configured incoming folder is used.")),
                        entry("uid", string("Stable IMAP UID for the message.")),
                        entry("bodyFormat", bodyFormat),
                        entry("includeHtml", bool("Legacy selection: false returns text, true returns both. Ignored for format selection when bodyFormat is supplied.", false)),
                        entry("maxBodyBytes", integer("Text output limit in UTF-8 bytes, applied after HTML conversion. Defaults to profile limits.maxBodyBytes (12000 initially).", 1, 100_000, 12_000)),
                        entry("maxHtmlBytes", integer("Independent HTML output limit in UTF-8 bytes. Defaults to profile limits.maxHtmlBytes (20000 initially). Never limits text conversion input.", 1, 500_000, 20_000))
                ),
                List.of("uid")
        );
    }

    public static Map<String, Object> getAttachment() {
        return object(
                props(
                        entry("mailbox", string("IMAP folder containing the message. Use the mailbox returned by searchMessages when available; otherwise the profile's first configured incoming folder is used.")),
                        entry("uid", string("Stable IMAP UID for the message.")),
                        entry("attachmentId", string("Attachment identifier returned by getMessage.")),
                        entry("maxBytes", integer("Maximum inline attachment bytes before base64 encoding. Use saveAttachment for larger files.", 1, 75_000, 75_000))
                ),
                List.of("uid", "attachmentId")
        );
    }

    public static Map<String, Object> getAttachmentInfo() {
        return object(
                props(
                        entry("mailbox", string("IMAP folder containing the message. Use the mailbox returned by searchMessages when available; otherwise the profile's first configured incoming folder is used.")),
                        entry("uid", string("Stable IMAP UID for the message.")),
                        entry("attachmentId", string("Optional attachment identifier returned by getMessage or getAttachmentInfo. When omitted, all attachments are returned."))
                ),
                List.of("uid")
        );
    }

    public static Map<String, Object> saveAttachment() {
        return object(
                props(
                        entry("mailbox", string("IMAP folder containing the message. Use the mailbox returned by searchMessages when available; otherwise the profile's first configured incoming folder is used.")),
                        entry("uid", string("Stable IMAP UID for the message.")),
                        entry("attachmentId", string("Attachment identifier returned by getMessage or getAttachmentInfo.")),
                        entry("directory", string("Optional relative subdirectory below the local attachment root. Absolute paths and '..' are rejected.")),
                        entry("filename", string("Optional saved filename. When omitted, the attachment filename is used. Existing files are never overwritten; a numeric suffix is added.")),
                        entry("maxBytes", integer("Maximum attachment bytes accepted for local saving.", 1, 50 * 1024 * 1024, 5 * 1024 * 1024))
                ),
                List.of("uid", "attachmentId")
        );
    }

    public static Map<String, Object> moveMessage() {
        return object(
                props(
                        entry("mailbox", string("IMAP folder currently containing the message. Use the mailbox returned by searchMessages when available; otherwise the profile's first configured incoming folder is used.")),
                        entry("uid", string("Stable IMAP UID for the message in the source folder.")),
                        entry("targetMailbox", string("IMAP folder where the message must be moved. The folder is created when the server allows it."))
                ),
                List.of("uid", "targetMailbox")
        );
    }

    public static Map<String, Object> deleteMessage() {
        return object(
                props(
                        entry("mailbox", string("IMAP folder currently containing the message. Use the mailbox returned by searchMessages when available; otherwise the profile's first configured incoming folder is used.")),
                        entry("uid", string("Stable IMAP UID for the message in the source folder. The message is moved to the configured trash folder."))
                ),
                List.of("uid")
        );
    }

    @SafeVarargs
    private static Map<String, Object> props(Map.Entry<String, Object>... entries) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : entries) {
            properties.put(entry.getKey(), entry.getValue());
        }
        return properties;
    }

    private static Map.Entry<String, Object> entry(String name, Object schema) {
        return Map.entry(name, schema);
    }

    private static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", new ArrayList<>(required));
        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map<String, Object> string(String description) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "string");
        schema.put("description", description);
        return schema;
    }

    private static Map<String, Object> string(String description, String defaultValue) {
        Map<String, Object> schema = string(description);
        schema.put("default", defaultValue);
        return schema;
    }

    private static Map<String, Object> date(String description) {
        Map<String, Object> schema = string(description);
        schema.put("format", "date");
        return schema;
    }

    private static Map<String, Object> bool(String description) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "boolean");
        schema.put("description", description);
        return schema;
    }

    private static Map<String, Object> bool(String description, boolean defaultValue) {
        Map<String, Object> schema = bool(description);
        schema.put("default", defaultValue);
        return schema;
    }

    private static Map<String, Object> integer(String description, int minimum, int maximum, int defaultValue) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "integer");
        schema.put("description", description);
        schema.put("minimum", minimum);
        schema.put("maximum", maximum);
        schema.put("default", defaultValue);
        return schema;
    }

    private static Map<String, Object> array(String description, Object itemSchema) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "array");
        schema.put("description", description);
        schema.put("items", itemSchema);
        return schema;
    }
}
