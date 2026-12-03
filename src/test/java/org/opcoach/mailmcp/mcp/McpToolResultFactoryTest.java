package org.opcoach.mailmcp.mcp;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.opcoach.mailmcp.config.MailLimits;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class McpToolResultFactoryTest {
    @Test
    void returnsIntactHtmlAboveTheOldGlobalLimit() throws Exception {
        var mapper = McpJsonDefaults.getMapper();
        String html = "<p data-test=\"quoted\">Échéance 😀</p>".repeat(8000);
        var result = new McpToolResultFactory(mapper, MailLimits.MESSAGE_RESULT_BYTES).success(Map.of("htmlBody", html));
        assertFalse(result.isError());
        String json = ((McpSchema.TextContent) result.content().getFirst()).text();
        Map<?, ?> decoded = mapper.readValue(json, Map.class);
        assertEquals(html, ((Map<?, ?>) decoded.get("data")).get("htmlBody"));
        assertEquals(result.structuredContent(), decoded);
        assertTrue(json.length() > 100_000);
    }

    @Test
    void rejectsOversizePayloadWithoutSlicingJsonOrKeepingUnboundedStructuredContent() throws Exception {
        var mapper = McpJsonDefaults.getMapper();
        var result = new McpToolResultFactory(mapper, 1000).success(Map.of("htmlBody", "x".repeat(2000)));
        assertTrue(result.isError());
        String json = ((McpSchema.TextContent) result.content().getFirst()).text();
        Map<?, ?> decoded = mapper.readValue(json, Map.class);
        assertEquals("response_too_large", ((Map<?, ?>) decoded.get("error")).get("code"));
        assertEquals(result.structuredContent(), decoded);
        assertFalse(decoded.containsKey("data"));
        assertFalse(json.contains("[content truncated]"));
    }
}
