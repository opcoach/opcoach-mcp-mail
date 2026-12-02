package org.opcoach.mailmcp.mail;

public record AttachmentPayload(String filename, String contentType, byte[] content) {

    public AttachmentPayload {
        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("filename is required for an attachment.");
        }
        if (contentType == null || contentType.isBlank()) {
            contentType = "application/octet-stream";
        }
        content = content == null ? new byte[0] : content.clone();
    }

    @Override public byte[] content() { return content.clone(); }

    public int size() {
        return content.length;
    }
}
