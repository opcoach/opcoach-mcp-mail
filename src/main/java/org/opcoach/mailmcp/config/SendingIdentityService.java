/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Bounded non-content profile authority. Credential resolution and SMTP stay inside the Mail manager. */
public final class SendingIdentityService implements AutoCloseable {
    public static final int SCHEMA_VERSION = 1;
    private static final int MAX_PROFILES = 64;
    private final ServerRegistry registry;
    private final Supplier<SecretStore> secrets;
    private final Map<String, String> environment;
    private final Function<ServerRegistration, RuntimeView> runtime;
    private final Probe probe;
    private final Clock clock;
    private final Duration timeout;
    private final Object admission = new Object();
    private final Map<String, Thread> active = new HashMap<>();
    private final Map<String, Instant> lastStarts = new HashMap<>();
    private boolean closed;

    /** Returns only public runtime state and a private opaque loaded-generation proof. */
    public record RuntimeView(boolean running, String revision, String generation) {
        /** Retains the simple injected-runtime constructor for embedded test/host adapters. */
        public RuntimeView(boolean running, String revision) { this(running, revision, revision); }
    }
    /** A probe never sends a message; implementations return bounded stage/reason enums only. */
    public interface Probe { SmtpResult check(MailConfiguration configuration, String password, String address); }
    /** SMTP capability evidence without credentials, recipients, paths or provider exception text. */
    public record SmtpResult(boolean ready, String reason, String stage, Map<String, String> capabilities) {
        /** Freezes result evidence and rejects arbitrary provider diagnostics. */
        public SmtpResult {
            if (!Set.of("SMTP_VERIFIED", "AUTHENTICATION_FAILED", "TLS_FAILED", "SMTP_UNAVAILABLE", "SENDER_NOT_AUTHORIZED", "VERIFICATION_UNSUPPORTED").contains(reason)
                    || !Set.of("SMTP", "AUTHENTICATION", "TLS", "SENDER_AUTHORITY").contains(stage)) throw new IllegalArgumentException("invalid_probe_result");
            capabilities = Map.copyOf(capabilities);
            if (!Set.of("tls", "smtp", "authentication", "senderAuthority").containsAll(capabilities.keySet())
                    || capabilities.values().stream().anyMatch(value -> !Set.of("PASSED", "FAILED", "UNKNOWN", "NOT_REQUIRED").contains(value))) throw new IllegalArgumentException("invalid_probe_result");
            if (ready && (!reason.equals("SMTP_VERIFIED") || !"PASSED".equals(capabilities.get("smtp"))
                    || !"PASSED".equals(capabilities.get("authentication")) || !"PASSED".equals(capabilities.get("senderAuthority"))
                    || !Set.of("PASSED", "NOT_REQUIRED").contains(capabilities.getOrDefault("tls", "")))) throw new IllegalArgumentException("invalid_probe_result");
        }
    }
    /** Closed public inventory row. Configuration and secret references are never part of this projection. */
    public record Profile(String profileId, List<String> addresses, boolean enabled, String revision, String configurationState,
            String runtimeState, String receivingState) { public Profile { addresses = List.copyOf(addresses); } }
    /** Completeness is required to prove address absence; a broken profile cannot silently disappear. */
    public record Inventory(int schemaVersion, String scope, boolean complete, String revision, List<Profile> profiles) {
        public Inventory { profiles = List.copyOf(profiles); }
    }
    /** Probe result is evidence of one bounded check, never send authorization or a promise of future delivery. */
    public record Result(int schemaVersion, String profileId, String address, String state, String reason, String stage,
            String existence, String revision, String fingerprint, String checkedAt, String expiresAt,
            Map<String, String> requiredCapabilities, String receivingState) {
        public Result { requiredCapabilities = Map.copyOf(requiredCapabilities); }
    }
    /** A changed public revision invalidates a request before any SMTP operation. */
    public static final class Conflict extends RuntimeException { public Conflict() { super("configuration_changed"); } }
    /** Bounded duplicate/rate/concurrency rejection has no profile or network effect. */
    public static final class Busy extends RuntimeException { public Busy() { super("probe_busy"); } }
    private record Snapshot(ServerRegistration registration, Profile profile, MailConfiguration configuration) { }

    /** Creates the standard manager service over injected existing authorities and a non-content SMTP driver. */
    public SendingIdentityService(ServerRegistry registry, Supplier<SecretStore> secrets, Function<ServerRegistration, RuntimeView> runtime, Probe probe) {
        this(registry, secrets, System.getenv(), runtime, probe, Clock.systemUTC(), Duration.ofSeconds(12));
    }
    /** Tests/embedded hosts can supply isolated credentials, time and a shorter bounded deadline. */
    public SendingIdentityService(ServerRegistry registry, Supplier<SecretStore> secrets, Map<String, String> environment,
            Function<ServerRegistration, RuntimeView> runtime, Probe probe, Clock clock, Duration timeout) {
        this.registry = Objects.requireNonNull(registry); this.secrets = Objects.requireNonNull(secrets); this.environment = Map.copyOf(environment);
        this.runtime = Objects.requireNonNull(runtime); this.probe = Objects.requireNonNull(probe); this.clock = Objects.requireNonNull(clock);
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(15)) > 0) throw new IllegalArgumentException("invalid_probe_timeout");
        this.timeout = timeout;

    }

    /** Enumerates registered public sender metadata without resolving any credential or contacting a mailbox. */
    public Inventory inventory() {
        List<Snapshot> snapshots = snapshots(); boolean complete = snapshots.size() == registrationCount();
        var profiles = snapshots.stream().map(Snapshot::profile).toList();
        complete &= profiles.stream().allMatch(item -> !item.addresses().isEmpty());
        complete &= profiles.stream().map(Profile::profileId).distinct().count() == profiles.size();
        synchronized (admission) { lastStarts.keySet().retainAll(profiles.stream().map(Profile::profileId).collect(java.util.stream.Collectors.toSet())); }
        return new Inventory(SCHEMA_VERSION, "INSTANCE_SHARED", complete,
                SendingIdentityRevision.opaque(registry.serversDir().toAbsolutePath().normalize() + profiles.toString()), profiles);
    }

    /** Checks one exact current registered sender; callers cannot cause profile creation, activation or credential rotation. */
    public Result check(String profileId, String rawAddress, String expectedRevision) {
        if (profileId == null || !profileId.matches("[A-Za-z0-9._-]{1,160}") || expectedRevision == null || !expectedRevision.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("invalid_request");
        String address = SendingIdentityAddress.normalize(rawAddress);
        Snapshot selected = select(profileId);
        if (selected == null) {
            boolean complete = inventory().complete();
            return result(profileId, address, complete ? "UNAVAILABLE" : "DEGRADED", complete ? "PROFILE_UNAVAILABLE" : "INVENTORY_UNVERIFIABLE",
                    "INVENTORY", complete ? "ABSENT" : "UNKNOWN", "", "", Map.of(), "UNKNOWN");
        }
        if (!selected.profile().revision().equals(expectedRevision)) throw new Conflict();
        if (!selected.profile().addresses().contains(address)) return result(profileId, address, "UNAVAILABLE", "ADDRESS_NOT_REGISTERED", "INVENTORY", "ABSENT", expectedRevision, "", Map.of(), selected.profile().receivingState());
        if (!selected.profile().enabled()) return result(profileId, address, "UNAVAILABLE", "PROFILE_DISABLED", "PROFILE", "PRESENT", expectedRevision, "", Map.of(), selected.profile().receivingState());
        if (selected.configuration() == null) return result(profileId, address, "DEGRADED", "CONFIGURATION_INVALID", "PROFILE", "PRESENT", expectedRevision, "", Map.of(), selected.profile().receivingState());
        var completed = new CompletableFuture<Result>();
        Thread task;
        synchronized (admission) {
            Instant now = clock.instant(); Instant previous = lastStarts.get(profileId);
            if (closed || active.size() >= 4 || active.containsKey(profileId)
                    || previous != null && Duration.between(previous, now).compareTo(Duration.ofSeconds(1)) < 0) throw new Busy();
            // Interrupting a virtual thread closes its blocking java.net socket, unlike a legacy pooled platform thread.
            task = Thread.ofVirtual().name("mail-sending-readiness").unstarted(() -> {
                Result value = null; RuntimeException failure = null;
                try { if (!completed.isCancelled()) value = execute(selected, address); }
                catch (RuntimeException unavailable) { failure = unavailable; }
                finally { synchronized (admission) { active.remove(profileId, Thread.currentThread()); } }
                if (failure != null) completed.completeExceptionally(failure);
                else if (value != null) completed.complete(value);
            });
            active.put(profileId, task); lastStarts.put(profileId, now);
            try { task.start(); } catch (RuntimeException unavailable) { active.remove(profileId); throw unavailable; }
        }
        try { return completed.get(timeout.toMillis(), TimeUnit.MILLISECONDS); }
        catch (TimeoutException unavailable) {
            completed.cancel(false); task.interrupt();
            return result(profileId, address, "DEGRADED", "PROBE_TIMEOUT", "TIMEOUT", "PRESENT", expectedRevision, "", Map.of(), selected.profile().receivingState());
        } catch (InterruptedException interrupted) {
            completed.cancel(false); task.interrupt(); Thread.currentThread().interrupt();
            return result(profileId, address, "DEGRADED", "PROBE_INTERRUPTED", "TIMEOUT", "PRESENT", expectedRevision, "", Map.of(), selected.profile().receivingState());
        } catch (ExecutionException unavailable) {
            return result(profileId, address, "DEGRADED", "PROBE_UNAVAILABLE", "SMTP", "PRESENT", expectedRevision, "", Map.of(), selected.profile().receivingState());
        }
    }

    /** Credentials are resolved twice inside the Mail owner to reject rotation/configuration races after network work. */
    private Result execute(Snapshot selected, String address) {
        Profile profile = selected.profile(); MailConfiguration configuration = selected.configuration();
        Snapshot before = select(profile.profileId());
        if (before == null || !profile.revision().equals(before.profile().revision())) return result(profile.profileId(), address,
                "DEGRADED", "CONFIGURATION_CHANGED", "PROFILE", "PRESENT", before == null ? "" : before.profile().revision(), "", Map.of(), profile.receivingState());
        String password;
        try { password = new SecretResolver(environment, secrets.get()).resolve(configuration).value(); }
        catch (RuntimeException locked) { return result(profile.profileId(), address, "DEGRADED", "CREDENTIALS_UNAVAILABLE", "VAULT", "PRESENT", profile.revision(), "", Map.of(), profile.receivingState()); }
        String credentialRevision = SendingIdentityRevision.runtime(configuration, password);
        SmtpResult checked = probe.check(configuration, password, address);
        Snapshot current = select(profile.profileId());
        String after;
        try { after = current == null || current.configuration() == null ? "" : SendingIdentityRevision.runtime(current.configuration(),
                new SecretResolver(environment, secrets.get()).resolve(current.configuration()).value()); }
        catch (RuntimeException changed) { after = ""; }
        if (current == null || !profile.revision().equals(current.profile().revision()) || !credentialRevision.equals(after)) {
            return result(profile.profileId(), address, "DEGRADED", "CONFIGURATION_CHANGED", "PROFILE", "PRESENT", current == null ? "" : current.profile().revision(), "", Map.of(), profile.receivingState());
        }
        if (!checked.ready()) return result(profile.profileId(), address, "DEGRADED", checked.reason(), checked.stage(), "PRESENT", profile.revision(),
                SendingIdentityRevision.opaque(profile.revision() + credentialRevision + checked.reason()), checked.capabilities(), profile.receivingState());
        RuntimeView active = runtime.apply(selected.registration());
        var capabilities = new LinkedHashMap<>(checked.capabilities());
        capabilities.put("mcp", active.running() && credentialRevision.equals(active.revision()) ? "PASSED" : "UNKNOWN");
        if (!active.running() || !credentialRevision.equals(active.revision())) {
            return result(profile.profileId(), address, "DEGRADED", active.running() ? "RUNTIME_GENERATION_UNKNOWN" : "RUNTIME_UNAVAILABLE", "MCP", "PRESENT", profile.revision(), "", capabilities, profile.receivingState());
        }
        return result(profile.profileId(), address, "READY", "SENDING_VERIFIED", "COMPLETE", "PRESENT", profile.revision(),
                SendingIdentityRevision.opaque(profile.revision() + credentialRevision + active.revision() + active.generation()), capabilities, profile.receivingState());
    }

    /** A duplicate registered ID is ambiguous even if both entries appear individually valid. */
    private Snapshot select(String id) {
        var matches = snapshots().stream().filter(item -> item.profile().profileId().equals(id)).toList();
        if (matches.size() > 1) throw new IllegalStateException("profile_ambiguous");
        return matches.isEmpty() ? null : matches.getFirst();
    }

    /** Bounds registry work before using the existing registration authority; no guessed path is accepted from a request. */
    private int registrationCount() {
        if (!Files.isDirectory(registry.serversDir(), LinkOption.NOFOLLOW_LINKS)) return 0;
        try (var files = Files.list(registry.serversDir())) { return (int) files.filter(path -> path.getFileName().toString().endsWith(".env")).limit(MAX_PROFILES + 1).count(); }
        catch (IOException unavailable) { throw new IllegalStateException("inventory_unavailable"); }
    }
    private List<Snapshot> snapshots() {
        if (registrationCount() > MAX_PROFILES) throw new IllegalStateException("inventory_limit");
        var rows = new ArrayList<Snapshot>();
        for (ServerRegistration registration : registry.list()) {
            if (!registration.profile().matches("[A-Za-z0-9._-]{1,160}")) continue;
            Properties properties = new Properties(); byte[] bytes = new byte[0]; List<String> addresses = List.of(); MailConfiguration configuration = null;
            String state = "INVALID";
            try {
                try (var input = Files.newInputStream(registration.configFile(), LinkOption.NOFOLLOW_LINKS)) {
                    bytes = input.readNBytes(65537); if (bytes.length > 65536) throw new IOException("profile_limit");
                }
                properties.load(new ByteArrayInputStream(bytes));
                addresses = List.of(SendingIdentityAddress.normalize(properties.getProperty("from.address")));
                configuration = new ConfigurationLoader(registration.configFile()).load(properties, registration.profile()); state = "CONFIGURED";
            } catch (IOException | RuntimeException invalid) { /* Presence metadata is retained independently from credential/configuration readiness. */ }
            RuntimeView active = runtime.apply(registration);
            String revision = SendingIdentityRevision.opaque(registry.serversDir().toAbsolutePath().normalize() + registration.toString()
                    + Base64.getEncoder().encodeToString(bytes) + active.toString());
            rows.add(new Snapshot(registration, new Profile(registration.profile(), addresses, true, revision, state,
                    active.running() ? active.revision().isEmpty() ? "UNVERIFIED" : "RUNNING" : "STOPPED",
                    "false".equals(properties.getProperty("receiving.enabled")) ? "UNCONFIGURED" : configuration == null ? "UNKNOWN" : "NOT_CHECKED"), configuration));
        }
        return List.copyOf(rows);
    }

    /** All public timestamps use UTC; the result expires after at most five minutes and contains no provider text. */
    private Result result(String profile, String address, String state, String reason, String stage, String existence,
            String revision, String fingerprint, Map<String, String> capabilities, String receiving) {
        Instant checked = clock.instant();
        return new Result(SCHEMA_VERSION, profile, address, state, reason, stage, existence, revision, fingerprint,
                checked.toString(), checked.plus(Duration.ofMinutes(5)).toString(), capabilities, receiving);
    }
    /** Cancels only this manager's bounded readiness workers. */
    @Override public void close() {
        List<Thread> tasks; synchronized (admission) { closed = true; tasks = List.copyOf(active.values()); }
        tasks.forEach(Thread::interrupt);
    }
}
