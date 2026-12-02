/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import static org.junit.jupiter.api.Assertions.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.modelcontextprotocol.json.McpJsonDefaults;

/** Exercises actual authenticated HTTP inventory/probes rather than bypassing the manager facade. */
class SendingIdentityHttpHandlerTest {
    @TempDir Path root;
    /** Token, schema, body limits and stale revisions fail before secret/probe effects; responses never include private state. */
    @Test void authenticatesAndRedactsVersionedOperations() throws Exception {
        var registry = new ServerRegistry(root); SendingIdentityServiceTest.register(registry, "sender", "sender@example.com");
        var calls = new AtomicInteger(); String token = UUID.randomUUID().toString(); String privateSecret = UUID.randomUUID().toString();
        try (var service = new SendingIdentityService(registry, () -> id -> Optional.of(privateSecret), Map.of(), registration -> new SendingIdentityService.RuntimeView(false, ""),
                (config, password, address) -> { calls.incrementAndGet(); return new SendingIdentityService.SmtpResult(false, "AUTHENTICATION_FAILED", "AUTHENTICATION", Map.of()); },
                Clock.systemUTC(), Duration.ofSeconds(1)); var executor = Executors.newVirtualThreadPerTaskExecutor(); var client = HttpClient.newHttpClient()) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); server.setExecutor(executor);
            server.createContext(SendingIdentityHttpHandler.PATH, new SendingIdentityHttpHandler(service, () -> token)); server.start();
            try {
                String base = "http://127.0.0.1:" + server.getAddress().getPort() + SendingIdentityHttpHandler.PATH;
                assertEquals(403, client.send(HttpRequest.newBuilder(URI.create(base)).GET().build(), HttpResponse.BodyHandlers.ofString()).statusCode());
                var inventory = client.send(HttpRequest.newBuilder(URI.create(base + "?token=" + token)).GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, inventory.statusCode()); assertEquals("no-store", inventory.headers().firstValue("cache-control").orElseThrow());
                assertFalse(inventory.body().contains(root.toString())); assertFalse(inventory.body().contains("private-login")); assertFalse(inventory.body().contains(privateSecret));
                var profile = service.inventory().profiles().getFirst();
                var json = McpJsonDefaults.getMapper(); String body = json.writeValueAsString(Map.of("profileId", "sender", "address", "sender@example.com", "expectedRevision", profile.revision()));
                for (String invalid : List.of(body.substring(0, body.length() - 1) + ",\"password\":\"PRIVATE_TEST_ONLY\"}", "[]", "{\"profileId\":7}")) {
                    var response = post(client, base + "/check?token=" + token, invalid); assertEquals(400, response.statusCode()); assertFalse(response.body().contains("PRIVATE_TEST_ONLY"));
                }
                assertEquals(0, calls.get());
                assertEquals(409, post(client, base + "/check?token=" + token, body.replace(profile.revision(), "0".repeat(64))).statusCode());
                var checked = post(client, base + "/check?token=" + token, body); assertEquals(200, checked.statusCode());
                assertTrue(checked.body().contains("AUTHENTICATION_FAILED")); assertFalse(checked.body().contains(privateSecret)); assertEquals(1, calls.get());
                assertEquals(429, post(client, base + "/check?token=" + token, body).statusCode());
                assertEquals(413, post(client, base + "/check?token=" + token, " ".repeat(4097)).statusCode());
            } finally { server.stop(0); }
        }
    }
    private static HttpResponse<String> post(HttpClient client, String uri, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(uri)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
