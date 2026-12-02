/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import com.sun.net.httpserver.*;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import java.io.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;

/** Authenticated closed JSON facade over the same non-content service used by embedded/headless consumers. */
public final class SendingIdentityHttpHandler implements HttpHandler {
    public static final String PATH = "/api/v1/sending-identities";
    private final SendingIdentityService service;
    private final Supplier<String> token;
    private final McpJsonMapper json = McpJsonDefaults.getMapper();
    /** Reuses the existing manager token; the API introduces no credential/profile store or browser token forwarding. */
    public SendingIdentityHttpHandler(SendingIdentityService service, Supplier<String> token) { this.service = service; this.token = token; }

    /** Authentication precedes enumeration, parsing, credential access and every network probe. */
    @Override public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!authorized(exchange)) { write(exchange, 403, Map.of("error", "forbidden")); return; }
            String path = exchange.getRequestURI().getPath();
            if (exchange.getRequestMethod().equals("GET") && path.equals(PATH)) { write(exchange, 200, service.inventory()); return; }
            if (exchange.getRequestMethod().equals("POST") && path.equals(PATH + "/check")) {
                if (!Objects.toString(exchange.getRequestHeaders().getFirst("Content-Type"), "").toLowerCase(Locale.ROOT).startsWith("application/json")) throw new IllegalArgumentException("invalid_request");
                byte[] bytes = exchange.getRequestBody().readNBytes(4097); if (bytes.length > 4096) { write(exchange, 413, Map.of("error", "request_too_large")); return; }
                Map<?, ?> request;
                try { request = json.readValue(bytes, Map.class); } catch (Exception invalid) { throw new IllegalArgumentException("invalid_request"); }
                if (request == null || !request.keySet().equals(Set.of("profileId", "address", "expectedRevision"))
                        || request.values().stream().anyMatch(value -> !(value instanceof String))) throw new IllegalArgumentException("invalid_request");
                write(exchange, 200, service.check((String) request.get("profileId"), (String) request.get("address"), (String) request.get("expectedRevision")));
                return;
            }
            write(exchange, 404, Map.of("error", "not_found"));
        } catch (SendingIdentityService.Conflict changed) { write(exchange, 409, Map.of("error", "configuration_changed")); }
        catch (SendingIdentityService.Busy busy) { exchange.getResponseHeaders().set("Retry-After", "1"); write(exchange, 429, Map.of("error", "probe_busy")); }
        catch (IllegalArgumentException invalid) { write(exchange, 400, Map.of("error", "invalid_request")); }
        catch (RuntimeException unavailable) { write(exchange, 503, Map.of("error", "sending_inventory_unavailable")); }
        finally { exchange.close(); }
    }

    /** Accepts the manager's private token without exposing it through diagnostics or a prefix comparison. */
    private boolean authorized(HttpExchange exchange) {
        String supplied = null; String query = exchange.getRequestURI().getRawQuery();
        if (query != null && query.length() < 4096) for (String part : query.split("&")) {
            int split = part.indexOf('=');
            if (split > 0 && URLDecoder.decode(part.substring(0, split), StandardCharsets.UTF_8).equals("token")) {
                if (supplied != null) return false;
                supplied = URLDecoder.decode(part.substring(split + 1), StandardCharsets.UTF_8);
            }
        }
        String expected = token.get();
        return supplied != null && expected != null && !expected.isBlank() && MessageDigest.isEqual(
                supplied.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8));
    }

    /** Serializes only closed service records and bounded stable error codes, with no-cache/nosniff headers. */
    private void write(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] body = json.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store"); exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, body.length); exchange.getResponseBody().write(body);
    }
}
