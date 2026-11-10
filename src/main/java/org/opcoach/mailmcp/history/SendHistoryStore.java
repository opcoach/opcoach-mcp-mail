package org.opcoach.mailmcp.history;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

public final class SendHistoryStore {
    public static final Comparator<SendAttempt> NEWEST_FIRST = Comparator
            .comparing(SendAttempt::startedAt).thenComparing(SendAttempt::id).reversed();
    private static final Pattern RECORD_NAME = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.json");
    private static final Object MUTATION_LOCK = new Object();
    private final Path directory;
    private final McpJsonMapper mapper = McpJsonDefaults.getMapper();

    private SendHistoryStore(Path directory) {
        this.directory = directory;
    }

    public static SendHistoryStore forConfig(Path configFile) {
        Path file = configFile.toAbsolutePath().normalize();
        return new SendHistoryStore(file.resolveSibling(file.getFileName() + ".send-history"));
    }

    public SendAttempt begin(List<String> recipients, String subject) {
        var attempt = new SendAttempt(UUID.randomUUID(), Instant.now(),
                recipients.stream().limit(5).map(value -> SendAttempt.boundedText(value, 254)).toList(),
                recipients.size(), SendAttempt.boundedText(subject, 240),
                SendAttempt.Status.UNCERTAIN, "No outcome recorded yet; the attempt may still be in progress.",
                null, SendAttempt.CopyStatus.UNKNOWN, null);
        mutate(() -> write(attempt));
        return attempt;
    }

    public void complete(SendAttempt attempt) {
        mutate(() -> {
            if (Files.isRegularFile(file(attempt.id()), LinkOption.NOFOLLOW_LINKS)) {
                write(attempt);
            }
        });
    }

    public long count() {
        try {
            return files().size();
        } catch (IOException exception) {
            throw unavailable(exception);
        }
    }

    public List<SendAttempt> list() {
        try {
            List<SendAttempt> attempts = new ArrayList<>();
            for (Path file : files()) {
                try {
                    attempts.add(mapper.readValue(Files.readAllBytes(file), SendAttempt.class));
                } catch (NoSuchFileException ignored) {
                    // The manager may delete an entry while a reader lists the journal.
                }
            }
            return attempts.stream().sorted(NEWEST_FIRST).toList();
        } catch (IOException exception) {
            throw unavailable(exception);
        }
    }

    public void delete(UUID id) {
        mutate(() -> Files.deleteIfExists(file(id)));
    }

    public void purge() {
        mutate(() -> {
            for (Path file : files()) {
                Files.deleteIfExists(file);
            }
        });
    }

    private List<Path> files() throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        requireDirectory();
        try (var entries = Files.list(directory)) {
            return entries.filter(path -> RECORD_NAME.matcher(path.getFileName().toString()).matches())
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .toList();
        }
    }

    private void write(SendAttempt attempt) throws IOException {
        Path temp = Files.createTempFile(directory, ".attempt-", ".tmp");
        try {
            Files.write(temp, mapper.writeValueAsBytes(attempt));
            Files.move(temp, file(attempt.id()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void mutate(IoAction action) {
        // A separate lock file also serializes independent manager and server processes.
        synchronized (MUTATION_LOCK) {
            try {
                if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                    Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(
                            PosixFilePermissions.fromString("rwx------")));
                } else {
                    Files.createDirectories(directory);
                }
                requireDirectory();
                try (FileChannel channel = FileChannel.open(directory.resolve(".lock"),
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                     var ignored = channel.lock()) {
                    action.run();
                }
            } catch (IOException exception) {
                throw unavailable(exception);
            }
        }
    }

    private void requireDirectory() throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Not a history directory");
        }
    }

    private Path file(UUID id) {
        return directory.resolve(id + ".json");
    }

    private static IllegalStateException unavailable(IOException exception) {
        return new IllegalStateException("Unable to access the local send history.", exception);
    }

    @FunctionalInterface
    private interface IoAction {
        void run() throws IOException;
    }
}
