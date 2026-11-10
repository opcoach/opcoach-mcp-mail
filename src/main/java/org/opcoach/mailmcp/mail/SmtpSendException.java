package org.opcoach.mailmcp.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.opcoach.mailmcp.history.SendAttempt;

final class SmtpSendException extends MailOperationException {
    private static final long serialVersionUID = 1L;
    private final SendAttempt.Status status;
    private final Integer smtpCode;

    SmtpSendException(SendAttempt.Status status, String detail, Integer smtpCode, Throwable cause) {
        super(detail, cause);
        this.status = status;
        this.smtpCode = smtpCode;
    }

    static SmtpSendException transmissionFailure(MessagingException exception) {
        Integer code = responseCode(exception);
        if (exception instanceof SendFailedException failed && failed.getValidSentAddresses() != null
                && failed.getValidSentAddresses().length > 0) {
            return new SmtpSendException(SendAttempt.Status.UNCERTAIN,
                    "SMTP reported that some recipients may have been accepted.", code, exception);
        }
        if (code != null) {
            return new SmtpSendException(SendAttempt.Status.FAILED, "SMTP refused the send.", code, exception);
        }
        return new SmtpSendException(SendAttempt.Status.UNCERTAIN,
                "No definitive SMTP confirmation was received. Check before resending.", null, exception);
    }

    private static Integer responseCode(MessagingException exception) {
        Exception current = exception;
        for (int depth = 0; depth < 16 && current instanceof MessagingException message; depth++) {
            int code = switch (message) {
                case SMTPSendFailedException failure -> failure.getReturnCode();
                case SMTPAddressFailedException failure -> failure.getReturnCode();
                default -> -1;
            };
            if (code >= 400 && code < 600) {
                return code;
            }
            current = message.getNextException();
        }
        return null;
    }

    SendAttempt.Status status() {
        return status;
    }

    Integer smtpCode() {
        return smtpCode;
    }
}
