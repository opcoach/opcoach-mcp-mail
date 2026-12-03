package org.opcoach.mailmcp.mail;

public record GetMessageQuery(String mailbox, long uid, boolean includeHtml, int maxBodyBytes,
                              BodyFormat bodyFormat, int maxHtmlBytes) {
    public GetMessageQuery(String mailbox, long uid, boolean includeHtml, int maxBodyBytes) {
        this(mailbox, uid, includeHtml, maxBodyBytes, null, 20_000);
    }

    public BodyFormat effectiveFormat() {
        return bodyFormat == null ? (includeHtml ? BodyFormat.BOTH : BodyFormat.TEXT) : bodyFormat;
    }
}
