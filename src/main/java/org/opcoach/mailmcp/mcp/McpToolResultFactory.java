package org.opcoach.mailmcp.mcp;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import org.opcoach.mailmcp.security.SafeErrorMessage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class McpToolResultFactory {

    private final McpJsonMapper jsonMapper;
    private final int maxResultBytes;

    public McpToolResultFactory(McpJsonMapper jsonMapper) {
        this(jsonMapper, 100_000);
    }

    public McpToolResultFactory(McpJsonMapper jsonMapper, int maxResultBytes) {
        this.jsonMapper = jsonMapper;
        this.maxResultBytes = maxResultBytes;
    }

    public McpSchema.CallToolResult success(Object data) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ok", true);
        payload.put("data", data == null ? Map.of() : data);
        try {
            String json = jsonMapper.writeValueAsString(payload);
            if (json.getBytes(StandardCharsets.UTF_8).length > maxResultBytes) {
                return failure("response_too_large", "Response exceeds the " + maxResultBytes
                        + " byte serialized payload limit. Request smaller body limits or fewer results.");
            }
            return result(payload, json, false);
        } catch (IOException exception) {
            return failure("serialization_error", "Response is not serializable.");
        }
    }

    public McpSchema.CallToolResult failure(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", SafeErrorMessage.clean(message));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ok", false);
        payload.put("error", error);
        try {
            return result(payload, jsonMapper.writeValueAsString(payload), true);
        } catch (IOException exception) {
            Map<String, Object> fallback = Map.of("ok", false, "error", Map.of("code", "serialization_error",
                    "message", "Response is not serializable."));
            return result(fallback, "{\"ok\":false,\"error\":{\"code\":\"serialization_error\",\"message\":\"Response is not serializable.\"}}", true);
        }
    }

    private static McpSchema.CallToolResult result(Map<String, Object> payload, String json, boolean error) {
        return McpSchema.CallToolResult.builder()
                .content(List.of(McpSchema.TextContent.builder(json).build()))
                .structuredContent(payload)
                .isError(error)
                .build();
    }
}
