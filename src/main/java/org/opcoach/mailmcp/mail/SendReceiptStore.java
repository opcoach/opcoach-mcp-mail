/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Website: https://www.opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.mail;

import io.modelcontextprotocol.json.McpJsonDefaults;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.function.Consumer;

/** Non-deletable submission authority, independent from the manager's removable outgoing history. */
public final class SendReceiptStore {
    private static final Object[] LOCKS = java.util.stream.IntStream.range(0, 64).mapToObj(i -> new Object()).toArray();
    private final Path directory;
    private final io.modelcontextprotocol.json.McpJsonMapper mapper = McpJsonDefaults.getMapper();
    public record Receipt(String idempotencyKey, String payloadHash, String status, String messageId,
            boolean html, String sentCopyStatus, String updatedAt) { }
    @FunctionalInterface public interface Submission {
        SendEmailResult send(Consumer<String> accepted);
    }
    public SendReceiptStore(Path configuration) { directory = configuration.toAbsolutePath().normalize().resolveSibling(configuration.getFileName() + ".send-receipts"); }
    public Receipt get(String key) {
        requireKey(key);
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return receipt(key, "", "not_found", "", false, "not_attempted");
        return locked(() -> {
            var existing = read(key);
            return existing == null ? receipt(key, "", "not_found", "", false, "not_attempted") : existing;
        });
    }
    public Receipt submit(SendEmailCommand command, Submission submission) {
        String key = command.idempotencyKey(); requireKey(key);
        return locked(() -> {
            String hash = digest(mapper.writeValueAsBytes(command));
            Receipt previous = read(key);
            if (previous != null) {
                if (!previous.payloadHash().equals(hash)) throw new IllegalArgumentException("Idempotency key already belongs to another message.");
                if (!previous.status().equals("failed")) return previous;
            }
            // Durable uncertainty precedes SMTP. Restart, timeout or a lost response must never replay it.
            write(receipt(key, hash, "uncertain", "", command.html(), "unknown"));
            try {
                SendEmailResult result = submission.send(messageId -> {
                    try { write(receipt(key, hash, "accepted", messageId, command.html(), "unknown")); }
                    catch (IOException failed) { throw unavailable(failed); }
                });
                Receipt accepted = receipt(key, hash, "accepted", result.messageId(), result.html(), result.sentCopyStatus());
                write(accepted); return accepted;
            } catch (RuntimeException failure) {
                Receipt observed = read(key);
                if (observed != null && observed.status().equals("accepted")) return observed;
                if (failure instanceof SmtpSendException smtp && smtp.status() == org.opcoach.mailmcp.history.SendAttempt.Status.FAILED) {
                    Receipt failed = receipt(key, hash, "failed", "", command.html(), "not_attempted"); write(failed); return failed;
                }
                // No raw exception, credential, SMTP response, recipient or message body enters this receipt.
                if (observed == null) throw new IOException("Submission receipt disappeared.");
                return observed;
            }
        });
    }
    private Receipt read(String key) throws IOException {
        Path file = file(key);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid receipt.");
        if (Files.size(file) > 8192) throw new IOException("Invalid receipt.");
        Receipt receipt = mapper.readValue(Files.readAllBytes(file), Receipt.class);
        if (!key.equals(receipt.idempotencyKey()) || !receipt.payloadHash().matches("[0-9a-f]{64}")
                || !java.util.Set.of("uncertain", "accepted", "failed").contains(receipt.status())) throw new IOException("Invalid receipt.");
        return receipt;
    }
    private void write(Receipt receipt) throws IOException {
        Path temporary = Files.createTempFile(directory, ".receipt-", ".tmp");
        try {
            Files.write(temporary, mapper.writeValueAsBytes(receipt));
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) { channel.force(true); }
            Files.move(temporary, file(receipt.idempotencyKey()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            // Windows does not permit opening a directory channel; the file itself is already forced.
            if (!System.getProperty("os.name", "").startsWith("Windows"))
                try (var channel = FileChannel.open(directory, StandardOpenOption.READ)) { channel.force(true); }
        } finally { Files.deleteIfExists(temporary); }
    }
    private Receipt locked(Operation operation) {
        synchronized (LOCKS[Math.floorMod(directory.hashCode(), LOCKS.length)]) {
            try {
                if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) Files.createDirectories(directory,
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
                else Files.createDirectories(directory);
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid receipt directory.");
                try (var channel = FileChannel.open(directory.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                        var lock = channel.lock()) { return operation.run(); }
            } catch (IOException failure) { throw unavailable(failure); }
        }
    }
    private Path file(String key) { return directory.resolve(digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".json"); }
    private static String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    static void requireKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9][A-Za-z0-9._:-]{15,127}")) throw new IllegalArgumentException("Invalid idempotency key.");
    }
    private static Receipt receipt(String key, String hash, String status, String id, boolean html, String copy) {
        return new Receipt(key, hash, status, id, html, copy, Instant.now().toString());
    }
    private static IllegalStateException unavailable(IOException failure) { return new IllegalStateException("Mail submission receipt unavailable.", failure); }
    @FunctionalInterface private interface Operation { Receipt run() throws IOException; }
}
