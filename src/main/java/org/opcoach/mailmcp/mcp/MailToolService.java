package org.opcoach.mailmcp.mcp;

import java.util.Map;

public interface MailToolService {

    Object sendEmail(Map<String, Object> arguments);

    /** Optional exact-key query; older service implementations remain source/binary compatible. */
    default Object getSendReceipt(Map<String, Object> arguments) { throw new UnsupportedOperationException("Submission receipts unavailable."); }

    Object listSendAttempts(Map<String, Object> arguments);

    Object listMailboxes(Map<String, Object> arguments);

    Object searchMessages(Map<String, Object> arguments);

    Object getMessage(Map<String, Object> arguments);

    Object getAttachment(Map<String, Object> arguments);

    Object getAttachmentInfo(Map<String, Object> arguments);

    Object saveAttachment(Map<String, Object> arguments);

    Object moveMessage(Map<String, Object> arguments);

    Object deleteMessage(Map<String, Object> arguments);
}
