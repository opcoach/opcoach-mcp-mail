package org.opcoach.mailmcp.mcp;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MailToolRegistryTest {

    @Test
    void exposesMailTools() {
        MailToolService stub = new StubMailToolService();
        MailToolRegistry registry = new MailToolRegistry(stub, McpJsonDefaults.getMapper());

        List<String> names = registry.toolSpecifications().stream()
                .map(McpServerFeatures.SyncToolSpecification::tool)
                .map(McpSchema.Tool::name)
                .toList();

        assertEquals(MailToolNames.ALL, names);
    }

    @Test
    void schemasUseStrictObjectRootsWithoutTopLevelCombinators() {
        MailToolRegistry registry = new MailToolRegistry(new StubMailToolService(), McpJsonDefaults.getMapper());

        for (McpServerFeatures.SyncToolSpecification specification : registry.toolSpecifications()) {
            Map<String, Object> schema = specification.tool().inputSchema();
            assertEquals("object", schema.get("type"), specification.tool().name());
            assertTrue(schema.containsKey("properties"), specification.tool().name());
            assertFalse(schema.containsKey("oneOf"), specification.tool().name());
            assertFalse(schema.containsKey("anyOf"), specification.tool().name());
            assertFalse(schema.containsKey("allOf"), specification.tool().name());
        }
    }

    @Test
    void searchMessagesSchemaSupportsClosedDateRangeAndUidCursorPaging() {
        Map<String, Object> schema = McpToolSchemas.searchMessages();
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");

        assertTrue(properties.containsKey("since"));
        assertTrue(properties.containsKey("until"));
        assertTrue(properties.containsKey("limit"));
        assertTrue(properties.containsKey("beforeUid"));
        assertEquals(List.of(), schema.get("required"));

        @SuppressWarnings("unchecked")
        Map<String, Object> beforeUid = (Map<String, Object>) properties.get("beforeUid");
        assertEquals("string", beforeUid.get("type"));
    }

    @Test
    void sendHistoryIsReadOnlyAndCannotSelectAnotherProfile() {
        var registry = new MailToolRegistry(new StubMailToolService(), McpJsonDefaults.getMapper());
        McpSchema.Tool tool = registry.toolSpecifications().stream().map(McpServerFeatures.SyncToolSpecification::tool)
                .filter(candidate -> candidate.name().equals(MailToolNames.LIST_SEND_ATTEMPTS)).findFirst().orElseThrow();
        assertEquals(Boolean.TRUE, tool.annotations().readOnlyHint());
        assertEquals(Boolean.FALSE, tool.annotations().openWorldHint());
        assertEquals(false, tool.inputSchema().get("additionalProperties"));
        assertEquals(java.util.Set.of("since", "until", "status", "limit", "cursor"),
                ((Map<?, ?>) tool.inputSchema().get("properties")).keySet());
    }

    @Test
    void getMessageUsesItsOwnBudgetAndReportsSourceSafetyErrors() {
        var mapper = McpJsonDefaults.getMapper();
        var registry = new MailToolRegistry(new StubMailToolService() {
            @Override public Object getMessage(Map<String, Object> arguments) {
                if (arguments.containsKey("oversize")) {
                    throw new org.opcoach.mailmcp.mail.MessageSourceLimitException("Source safety limit exceeded.");
                }
                return Map.of("htmlBody", "x".repeat(150_000));
            }
        }, mapper);
        var specification = registry.toolSpecifications().stream()
                .filter(tool -> tool.tool().name().equals(MailToolNames.GET_MESSAGE)).findFirst().orElseThrow();
        var result = specification.callHandler().apply(null, new McpSchema.CallToolRequest("getMessage", Map.of()));
        assertFalse(result.isError());
        var failure = specification.callHandler().apply(null, new McpSchema.CallToolRequest("getMessage", Map.of("oversize", true)));
        assertTrue(failure.isError());
        assertEquals("message_source_too_large", ((Map<?, ?>) ((Map<?, ?>) failure.structuredContent()).get("error")).get("code"));
    }

    @Test
    void getMessageSchemaAdvertisesIndependentUtf8Limits() {
        var properties = (Map<?, ?>) McpToolSchemas.getMessage().get("properties");
        assertEquals(List.of("text", "html", "both"), ((Map<?, ?>) properties.get("bodyFormat")).get("enum"));
        assertEquals(100_000, ((Map<?, ?>) properties.get("maxBodyBytes")).get("maximum"));
        assertEquals(500_000, ((Map<?, ?>) properties.get("maxHtmlBytes")).get("maximum"));
        assertEquals(20_000, ((Map<?, ?>) properties.get("maxHtmlBytes")).get("default"));
    }

    private static class StubMailToolService implements MailToolService {

        @Override
        public Object sendEmail(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object listSendAttempts(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object listMailboxes(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object searchMessages(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object getMessage(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object getAttachment(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object getAttachmentInfo(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object saveAttachment(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object moveMessage(Map<String, Object> arguments) {
            return ok();
        }

        @Override
        public Object deleteMessage(Map<String, Object> arguments) {
            return ok();
        }

        private static Map<String, Object> ok() {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("status", "ok");
            return data;
        }
    }
}
