package org.opcoach.mailmcp.mcp;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.opcoach.mailmcp.config.ConfigurationException;
import org.opcoach.mailmcp.config.MailLimits;
import org.opcoach.mailmcp.mail.MessageSourceLimitException;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class MailToolRegistry {

    private final MailToolService mailToolService;
    private final McpToolResultFactory resultFactory;
    private final McpToolResultFactory messageResultFactory;

    public MailToolRegistry(MailToolService mailToolService, McpJsonMapper jsonMapper) {
        this.mailToolService = mailToolService;
        this.resultFactory = new McpToolResultFactory(jsonMapper);
        this.messageResultFactory = new McpToolResultFactory(jsonMapper, MailLimits.MESSAGE_RESULT_BYTES);
    }

    public List<McpServerFeatures.SyncToolSpecification> toolSpecifications() {
        return List.of(
                tool(MailToolNames.SEND_EMAIL, "Sends a MIME email through SMTP.", McpToolSchemas.sendEmail(), mailToolService::sendEmail),
                tool(MailToolNames.GET_SEND_RECEIPT, "Reads one profile-scoped idempotent submission receipt. SMTP acceptance does not confirm delivery.", McpToolSchemas.getSendReceipt(), mailToolService::getSendReceipt),
                tool(MailToolNames.LIST_SEND_ATTEMPTS, "Reads local send attempts for this profile, newest first.",
                        McpToolSchemas.listSendAttempts(), mailToolService::listSendAttempts),
                tool(MailToolNames.LIST_MAILBOXES, "Lists available IMAP folders.", McpToolSchemas.listMailboxes(), mailToolService::listMailboxes),
                tool(MailToolNames.SEARCH_MESSAGES, "Searches emails with text/date filters and a conservative limit.", McpToolSchemas.searchMessages(), mailToolService::searchMessages),
                tool(MailToolNames.GET_MESSAGE, "Reads a specific message by IMAP UID.", McpToolSchemas.getMessage(), mailToolService::getMessage),
                tool(MailToolNames.GET_ATTACHMENT, "Retrieves a small attachment inline by identifier.", McpToolSchemas.getAttachment(), mailToolService::getAttachment),
                tool(MailToolNames.GET_ATTACHMENT_INFO, "Lists attachment metadata for a message without downloading contents.", McpToolSchemas.getAttachmentInfo(), mailToolService::getAttachmentInfo),
                tool(MailToolNames.SAVE_ATTACHMENT, "Saves one attachment to the local server disk without returning its contents.", McpToolSchemas.saveAttachment(), mailToolService::saveAttachment),
                tool(MailToolNames.MOVE_MESSAGE, "Moves one IMAP message to another folder.", McpToolSchemas.moveMessage(), mailToolService::moveMessage),
                tool(MailToolNames.DELETE_MESSAGE, "Moves one IMAP message to the configured trash folder.", McpToolSchemas.deleteMessage(), mailToolService::deleteMessage)
        );
    }

    private McpServerFeatures.SyncToolSpecification tool(
            String name,
            String description,
            Map<String, Object> inputSchema,
            Function<Map<String, Object>, Object> handler
    ) {
        var builder = McpSchema.Tool.builder(name, inputSchema).description(description);
        if (MailToolNames.LIST_SEND_ATTEMPTS.equals(name)) {
            builder.annotations(McpSchema.ToolAnnotations.builder().readOnlyHint(true).openWorldHint(false).build());
        }

        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(builder.build())
                .callHandler((_, request) -> callTool(name, handler, request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult callTool(String toolName, Function<Map<String, Object>, Object> handler, Map<String, Object> arguments) {
        try {
            Object result = handler.apply(arguments == null ? Map.of() : arguments);
            return (MailToolNames.GET_MESSAGE.equals(toolName) ? messageResultFactory : resultFactory).success(result);
        } catch (MessageSourceLimitException exception) {
            return resultFactory.failure("message_source_too_large", exception.getMessage());
        } catch (IllegalArgumentException | ConfigurationException exception) {
            return resultFactory.failure("invalid_request", exception.getMessage());
        } catch (Exception exception) {
            return resultFactory.failure("mail_operation_failed", "Tool " + toolName + " failed: " + exception.getMessage());
        }
    }
}
