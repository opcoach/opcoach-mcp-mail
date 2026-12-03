package org.opcoach.mailmcp.mail;

public record BodyMetadata(String textSource, BodySize text, BodySize html) {
    public record BodySize(boolean requested, Boolean available, boolean truncated,
                           Integer originalBytes, int returnedBytes, int limitBytes) {
        static BodySize unrequested(int limit) {
            return new BodySize(false, null, false, null, 0, limit);
        }
    }
}
