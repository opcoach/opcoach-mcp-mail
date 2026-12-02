/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.modelcontextprotocol.json.McpJsonDefaults;

/** Exercises real registered-profile/configuration authority and safe evidence under races, failures and concurrency. */
class SendingIdentityServiceTest {
    @TempDir Path root;
    private static final SendingIdentityService.SmtpResult VERIFIED = new SendingIdentityService.SmtpResult(true, "SMTP_VERIFIED", "SMTP",
            Map.of("smtp", "PASSED", "authentication", "PASSED", "senderAuthority", "PASSED", "tls", "NOT_REQUIRED"));

    /** Presence is public configuration, independent of credentials and runtime discovery; incomplete inventory never proves absence. */
    @Test void inventoriesKnownProfilesWithoutSecretsOrNetworkAndRetainsUncertainty() throws Exception {
        var registry = new ServerRegistry(root); register(registry, "sender", "Agent@Example.com");
        var secretReads = new AtomicInteger(); var probes = new AtomicInteger();
        try (var service = new SendingIdentityService(registry, () -> profile -> { secretReads.incrementAndGet(); throw new ConfigurationException("PRIVATE_STORE_DETAIL"); },
                Map.of(), registration -> new SendingIdentityService.RuntimeView(false, ""), (config, password, address) -> { probes.incrementAndGet(); return VERIFIED; }, new MutableClock(), Duration.ofSeconds(1))) {
            var inventory = service.inventory(); assertTrue(inventory.complete()); assertEquals("Agent@example.com", inventory.profiles().getFirst().addresses().getFirst());
            assertEquals(0, secretReads.get()); assertEquals(0, probes.get());
            String json = McpJsonDefaults.getMapper().writeValueAsString(inventory);
            assertFalse(json.contains(root.toString())); assertFalse(json.contains("PRIVATE_STORE_DETAIL")); assertFalse(json.contains("private-login"));
            var profile = inventory.profiles().getFirst(); var result = service.check(profile.profileId(), profile.addresses().getFirst(), profile.revision());
            assertEquals("DEGRADED", result.state()); assertEquals("PRESENT", result.existence()); assertEquals("VAULT", result.stage()); assertEquals(0, probes.get());
            Files.writeString(registry.serversDir().resolve("broken.env"), "PROFILE=broken\n");
            assertFalse(service.inventory().complete());
            var unknown = service.check("unresolved", "unresolved@example.com", "0".repeat(64));
            assertEquals("UNKNOWN", unknown.existence()); assertEquals("DEGRADED", unknown.state());
        }
    }

    /** Exact sender/profile/revision validation precedes credential reads and SMTP work. */
    @Test void rejectsUnsafeSelectionAndDoesNotAdoptAliases() throws Exception {
        var registry = new ServerRegistry(root); register(registry, "sender", "sender@example.com"); var calls = new AtomicInteger();
        try (var service = service(registry, new AtomicReference<>("fixture"), new MutableClock(), (config, secret, address) -> { calls.incrementAndGet(); return VERIFIED; })) {
            var profile = service.inventory().profiles().getFirst();
            assertThrows(SendingIdentityService.Conflict.class, () -> service.check("sender", "sender@example.com", "0".repeat(64)));
            for (String invalid : List.of("a@example.com\r\nBcc: other@example.com", "Name <sender@example.com>", "a@example.com,b@example.com", "a..b@example.com")) {
                assertThrows(IllegalArgumentException.class, () -> service.check("sender", invalid, profile.revision()));
            }
            assertThrows(IllegalArgumentException.class, () -> service.check("../profile", "sender@example.com", profile.revision()));
            assertEquals("UNAVAILABLE", service.check("sender", "forwarder@example.com", profile.revision()).state());
            assertEquals("ABSENT", service.check("unknown", "sender@example.com", "0".repeat(64)).existence());
            assertEquals(0, calls.get());
        }
    }

    /** Positive SMTP is insufficient when the running endpoint has a different/unknown loaded generation. */
    @Test void bindsCredentialsRuntimeGenerationAndExpiry() throws Exception {
        var registry = new ServerRegistry(root); var registration = register(registry, "sender", "sender@example.com");
        var password = new AtomicReference<>(UUID.randomUUID().toString()); var clock = new MutableClock();
        var configuration = new ConfigurationLoader(registration.configFile()).load("sender");
        var loaded = new AtomicReference<>(SendingIdentityRevision.runtime(configuration, password.get())); var generation = new AtomicReference<>("first");
        try (var service = new SendingIdentityService(registry, () -> profile -> Optional.of(password.get()), Map.of(),
                ignored -> new SendingIdentityService.RuntimeView(true, loaded.get(), generation.get()), (config, secret, address) -> VERIFIED, clock, Duration.ofSeconds(1))) {
            var profile = service.inventory().profiles().getFirst(); var first = service.check("sender", "sender@example.com", profile.revision());
            assertEquals("READY", first.state()); assertEquals("PASSED", first.requiredCapabilities().get("mcp")); assertEquals("UNCONFIGURED", first.receivingState());
            assertEquals(Duration.ofMinutes(5), Duration.between(Instant.parse(first.checkedAt()), Instant.parse(first.expiresAt())));
            assertFalse(first.fingerprint().contains(password.get()));
            assertThrows(SendingIdentityService.Busy.class, () -> service.check("sender", "sender@example.com", profile.revision()));
            clock.advance(); password.set(UUID.randomUUID().toString());
            assertEquals("RUNTIME_GENERATION_UNKNOWN", service.check("sender", "sender@example.com", profile.revision()).reason());
            loaded.set(SendingIdentityRevision.runtime(configuration, password.get())); generation.set("second"); clock.advance();
            var next = service.inventory().profiles().getFirst(); assertNotEquals(profile.revision(), next.revision());
            var verified = service.check("sender", "sender@example.com", next.revision()); assertEquals("READY", verified.state()); assertNotEquals(first.fingerprint(), verified.fingerprint());
        }
    }

    /** A credential rotation during verification cannot return the preceding successful result. */
    @Test void rejectsRotationAndProfileWithdrawalDuringProbe() throws Exception {
        var registry = new ServerRegistry(root); register(registry, "sender", "sender@example.com"); var password = new AtomicReference<>("first-fixture");
        try (var service = service(registry, password, new MutableClock(), (config, secret, address) -> { password.set("second-fixture"); return VERIFIED; })) {
            var profile = service.inventory().profiles().getFirst(); var result = service.check("sender", "sender@example.com", profile.revision());
            assertEquals("DEGRADED", result.state()); assertEquals("CONFIGURATION_CHANGED", result.reason()); assertTrue(result.fingerprint().isEmpty());
        }
        try (var service = service(registry, password, new MutableClock(), (config, secret, address) -> { registry.delete("sender"); return VERIFIED; })) {
            var profile = service.inventory().profiles().getFirst(); assertEquals("CONFIGURATION_CHANGED", service.check("sender", "sender@example.com", profile.revision()).reason());
        }
    }

    /** A single stalled profile keeps its duplicate gate and cannot occupy every worker or block a healthy sender. */
    @Test void boundsTimeoutDeduplicationAndFailureIsolation() throws Exception {
        var registry = new ServerRegistry(root); register(registry, "slow", "slow@example.com"); register(registry, "healthy", "healthy@example.com");
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var secret = new AtomicReference<>("fixture");
        var clock = new MutableClock();
        try (var service = new SendingIdentityService(registry, () -> id -> Optional.of(secret.get()), Map.of(), registration -> {
            var config = new ConfigurationLoader(registration.configFile()).load(registration.profile());
            return new SendingIdentityService.RuntimeView(true, SendingIdentityRevision.runtime(config, secret.get()));
        }, (config, password, address) -> {
            if (config.profile().equals("slow")) { entered.countDown(); while (release.getCount() > 0) try { release.await(); } catch (InterruptedException ignored) { } }
            return VERIFIED;
        }, clock, Duration.ofMillis(120))) {
            var profiles = service.inventory().profiles(); var slow = profiles.stream().filter(p -> p.profileId().equals("slow")).findFirst().orElseThrow();
            var healthy = profiles.stream().filter(p -> p.profileId().equals("healthy")).findFirst().orElseThrow();
            var result = service.check("slow", "slow@example.com", slow.revision()); assertTrue(entered.await(1, TimeUnit.SECONDS)); assertEquals("PROBE_TIMEOUT", result.reason());
            clock.advance(); assertThrows(SendingIdentityService.Busy.class, () -> service.check("slow", "slow@example.com", slow.revision()));
            assertEquals("READY", service.check("healthy", "healthy@example.com", healthy.revision()).state());
        } finally { release.countDown(); }
    }

    /** Default and explicit SMTP-only profiles survive writer/loader/export/import without inventing receiving transport. */
    @Test void preservesSendingOnlyProfilesThroughTransfer() throws Exception {
        var registry = new ServerRegistry(root); var registration = register(registry, "sender", "sender@example.com");
        var configuration = new ConfigurationLoader(registration.configFile()).load("sender");
        assertFalse(configuration.receivingEnabled()); assertNull(configuration.imap());
        var transfer = new ProfileTransfer(); var imported = transfer.read(transfer.write(List.of(transfer.snapshot(registration, configuration)))).getFirst();
        assertFalse(imported.receivingEnabled()); assertFalse(imported.draft().receivingEnabled());
        new ConfigurationWriter(root.resolve("restored.properties")).write(imported.draft());
        assertFalse(new ConfigurationLoader(root.resolve("restored.properties")).load("sender").receivingEnabled());
    }

    /** Supplies a real registered SMTP-only configuration; neither the URI nor credentials are caller supplied. */
    static ServerRegistration register(ServerRegistry registry, String id, String address) {
        new ConfigurationWriter(registry.configFile(id)).write(new ConfigurationDraft(id, "", 993, ConnectionSecurity.SSL_TLS,
                "127.0.0.1", 2525, ConnectionSecurity.NONE, "private-login", address, "", "", "", "", "", false));
        var registration = new ServerRegistration(id, registry.configFile(id), registry.runDir(id), "127.0.0.1", 8095);
        registry.write(registration); return registration;
    }
    private SendingIdentityService service(ServerRegistry registry, AtomicReference<String> password, MutableClock clock, SendingIdentityService.Probe probe) {
        return new SendingIdentityService(registry, () -> id -> Optional.of(password.get()), Map.of(), registration -> {
            var config = new ConfigurationLoader(registration.configFile()).load(registration.profile());
            return new SendingIdentityService.RuntimeView(true, SendingIdentityRevision.runtime(config, password.get()));
        }, probe, clock, Duration.ofSeconds(1));
    }
    /** Advances cooldown time without sleeping or mutating the system clock. */
    static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-02T10:00:00Z");
        void advance() { now = now.plusSeconds(2); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
