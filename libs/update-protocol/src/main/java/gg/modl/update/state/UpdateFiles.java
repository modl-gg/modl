package gg.modl.update.state;

import gg.modl.update.host.HostLocks;
import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.Json;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import gg.modl.update.json.StateFormat;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.KeyRevocations;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

public final class UpdateFiles {
    public static final String DIRECTORY = "updates";
    public static final String VERSIONS = "versions";
    public static final String RUN = "run";
    public static final String PENDING = "pending.json";
    public static final String COMMITTED = "committed.json";
    public static final String LAST_FAILURE = "last-failure.json";
    public static final String REVOKED_KEYS = "revoked-keys.json";
    public static final String PLUGIN_UPDATE = "plugin-update.json";
    public static final String PLUGIN_UPDATE_LOCK = "plugin-update.lock";
    public static final String STATE_LOCK = "state.lock";
    public static final int REVOKED_KEYS_FORMAT = 1;
    public static final int MAX_STATE_BYTES = 64 * 1024;

    private static final String REVOCATIONS = "revocations";
    private static final Set<String> REVOKED_KEYS_FIELDS = LaterFields.known("format", "keys", REVOCATIONS);
    private static final String TEMPORARY_SUFFIX = ".tmp";
    private static final long STALE_TEMPORARY_MILLIS = TimeUnit.MINUTES.toMillis(10);
    private static final Set<PosixFilePermission> OWNER_ONLY =
        EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    private final Path root;

    public UpdateFiles(Path dataDirectory) {
        this.root = dataDirectory.toAbsolutePath().normalize().resolve(DIRECTORY);
    }

    public Path root() {
        return root;
    }

    public Path pendingFile() {
        return root.resolve(PENDING);
    }

    public Path committedFile() {
        return root.resolve(COMMITTED);
    }

    public Path lastFailureFile() {
        return root.resolve(LAST_FAILURE);
    }

    public Path pluginUpdateFile() {
        return root.resolve(PLUGIN_UPDATE);
    }

    public Path pluginUpdateLock() {
        return root.resolve(PLUGIN_UPDATE_LOCK);
    }

    public Path versionDirectory(ReleaseVersion version) {
        return root.resolve(VERSIONS).resolve(version.toString());
    }

    public Path runDirectory() {
        return root.resolve(RUN);
    }

    public Path artifactPath(ReleaseVersion version, ArtifactKind kind) {
        return versionDirectory(version).resolve(kind.fileName(version));
    }

    public String relativeArtifact(ReleaseVersion version, ArtifactKind kind) {
        return root.relativize(artifactPath(version, kind)).toString().replace(File.separatorChar, '/');
    }

    public Path envelope(ReleaseVersion version) {
        return versionDirectory(version).resolve(SignedRelease.ENVELOPE_FILE);
    }

    public Path resolve(String relativeArtifact) throws UpdateStateException {
        Path resolved = root.resolve(relativeArtifact).normalize();
        if (!resolved.startsWith(root.resolve(VERSIONS)) || resolved.equals(root.resolve(VERSIONS))) {
            throw unusable(root, "names an artifact outside " + root.resolve(VERSIONS) + ": " + relativeArtifact, null);
        }
        return resolved;
    }

    public ReleaseVersion versionOf(String relativeArtifact) throws UpdateStateException {
        Path relative = root.resolve(VERSIONS).relativize(resolve(relativeArtifact));
        ReleaseVersion version = relative.getNameCount() == 2 ? ReleaseVersion.tryParse(relative.getName(0).toString()) : null;
        if (version == null) {
            throw unusable(root, "names an artifact without a version folder: " + relativeArtifact, null);
        }
        return version;
    }

    public boolean hasState() {
        return Files.exists(pendingFile()) || Files.exists(committedFile());
    }

    public @Nullable UpdateTransaction readPending() throws UpdateStateException {
        JsonFields fields = read(pendingFile());
        if (fields == null) {
            return null;
        }
        try {
            return UpdateTransaction.fromJson(fields);
        } catch (InvalidJsonFieldException | RuntimeException e) {
            throw damaged(pendingFile(), e);
        }
    }

    public void writePending(UpdateTransaction transaction) throws IOException {
        locked(() -> {
            writeAtomically(pendingFile(), Json.write(transaction.toJson()));
            return null;
        });
    }

    public UpdateTransaction replacePending(UpdateTransaction transaction) throws IOException {
        return locked(() -> {
            UpdateTransaction recorded = readPending();
            UpdateTransaction written = keepingTimeout(transaction, recorded);
            writeAtomically(pendingFile(), Json.write(written.toJson()));
            return written;
        });
    }

    private static UpdateTransaction keepingTimeout(UpdateTransaction transaction, @Nullable UpdateTransaction recorded) {
        if (recorded == null || !recorded.id().equals(transaction.id()) || recorded.timedOutAt() == null
            || transaction.timedOutAt() != null) {
            return transaction;
        }
        String reason = transaction.failure() != null ? transaction.failure() : recorded.failure();
        return transaction.timedOut(recorded.timedOutAt(), reason == null ? "The update attempt timed out" : reason);
    }

    public @Nullable UpdateTransaction updatePending(String transactionId, UnaryOperator<UpdateTransaction> change)
            throws IOException {
        return locked(() -> {
            UpdateTransaction current = readPending();
            if (current == null || !current.id().equals(transactionId)) {
                return null;
            }
            UpdateTransaction changed = change.apply(current);
            if (!changed.equals(current)) {
                writeAtomically(pendingFile(), Json.write(changed.toJson()));
            }
            return changed;
        });
    }

    public boolean commitPending(UpdateTransaction started, Instant at) throws IOException {
        return locked(() -> {
            UpdateTransaction current = readPending();
            if (current == null || !current.awaitsCommitOf(started.id())) {
                return false;
            }
            writeAtomically(committedFile(), Json.write(CommittedUpdate.of(started, at).toJson()));
            deleteDurably(pendingFile());
            return true;
        });
    }

    public void deletePending() throws IOException {
        locked(() -> {
            deleteDurably(pendingFile());
            return null;
        });
    }

    <T extends @Nullable Object> T locked(HostLocks.LockedAction<T> action) throws IOException {
        Files.createDirectories(root);
        return HostLocks.exclusively(root.resolve(STATE_LOCK), action);
    }

    public KeyRevocations readRevokedKeys() throws UpdateStateException {
        return revocations(read(revokedKeysFile()));
    }

    public void recordRevokedKeys(KeyRevocations revoked) throws IOException {
        if (revoked.isEmpty()) {
            return;
        }
        locked(() -> {
            JsonFields recorded = read(revokedKeysFile());
            KeyRevocations current = revocations(recorded);
            KeyRevocations merged = current.plus(revoked);
            if (!merged.equals(current)) {
                Map<String, Object> json = new LinkedHashMap<String, Object>();
                json.put("format", REVOKED_KEYS_FORMAT);
                json.put("keys", new ArrayList<Object>(merged.keys()));
                json.put(REVOCATIONS, revocationEntries(recorded, current, revoked));
                LaterFields later = recorded == null ? LaterFields.NONE : LaterFields.of(recorded, REVOKED_KEYS_FIELDS);
                writeAtomically(revokedKeysFile(), Json.write(later.appendTo(json)));
            }
            return null;
        });
    }

    private KeyRevocations revocations(@Nullable JsonFields fields) throws UpdateStateException {
        if (fields == null) {
            return KeyRevocations.NONE;
        }
        try {
            StateFormat.require(fields, REVOKED_KEYS_FORMAT);
            Map<String, Set<String>> revokers = new LinkedHashMap<String, Set<String>>();
            for (String key : fields.optionalTexts("keys")) {
                revokers.put(key, new LinkedHashSet<String>());
            }
            for (JsonFields entry : fields.optionalObjects(REVOCATIONS)) {
                String key = entry.text("key");
                Set<String> by = revokers.get(key);
                if (by == null) {
                    by = new LinkedHashSet<String>();
                    revokers.put(key, by);
                }
                by.addAll(entry.optionalTexts("by"));
            }
            return KeyRevocations.of(revokers);
        } catch (InvalidJsonFieldException | RuntimeException e) {
            throw damaged(revokedKeysFile(), e);
        }
    }

    private List<Object> revocationEntries(@Nullable JsonFields recorded, KeyRevocations current, KeyRevocations added)
            throws UpdateStateException {
        List<Object> entries = new ArrayList<Object>();
        if (recorded != null) {
            try {
                for (JsonFields entry : recorded.optionalObjects(REVOCATIONS)) {
                    entries.add(entry.except(Collections.<String>emptySet()));
                }
            } catch (InvalidJsonFieldException e) {
                throw damaged(revokedKeysFile(), e);
            }
        }
        for (String key : added.keys()) {
            Set<String> newRevokers = new TreeSet<String>(added.revokers(key));
            newRevokers.removeAll(current.revokers(key));
            if (!newRevokers.isEmpty()) {
                Map<String, Object> entry = new LinkedHashMap<String, Object>();
                entry.put("key", key);
                entry.put("by", new ArrayList<Object>(newRevokers));
                entries.add(entry);
            }
        }
        return entries;
    }

    private Path revokedKeysFile() {
        return root.resolve(REVOKED_KEYS);
    }

    public @Nullable CommittedUpdate readCommitted() throws UpdateStateException {
        JsonFields fields = read(committedFile());
        if (fields == null) {
            return null;
        }
        try {
            return CommittedUpdate.fromJson(fields);
        } catch (InvalidJsonFieldException | RuntimeException e) {
            throw damaged(committedFile(), e);
        }
    }

    public void writeCommitted(CommittedUpdate committed) throws IOException {
        locked(() -> {
            writeAtomically(committedFile(), Json.write(committed.toJson()));
            return null;
        });
    }

    public @Nullable FailedUpdate readLastFailure() throws UpdateStateException {
        JsonFields fields = read(lastFailureFile());
        if (fields == null) {
            return null;
        }
        try {
            return FailedUpdate.fromJson(fields);
        } catch (InvalidJsonFieldException | RuntimeException e) {
            throw damaged(lastFailureFile(), e);
        }
    }

    public void writeLastFailure(FailedUpdate failure) throws IOException {
        locked(() -> {
            writeAtomically(lastFailureFile(), Json.write(failure.toJson()));
            return null;
        });
    }

    public void recordStranded(UpdateTransaction stranded, Instant at) throws IOException {
        FailedUpdate failure = FailedUpdate.of(stranded, at, false);
        locked(() -> {
            if (!recordsAlready(failure, stranded)) {
                writeAtomically(lastFailureFile(), Json.write(failure.toJson()));
            }
            return null;
        });
    }

    private boolean recordsAlready(FailedUpdate failure, UpdateTransaction stranded) {
        FailedUpdate recorded;
        try {
            recorded = readLastFailure();
        } catch (UpdateStateException unreadable) {
            return false;
        }
        if (recorded == null) {
            return false;
        }
        String transaction = recorded.transaction();
        if (transaction != null) {
            return transaction.equals(stranded.id());
        }
        return recorded.sameOutcomeAs(failure) && !recorded.failedAt().isBefore(stranded.createdAt());
    }

    public void deleteLastFailure() throws IOException {
        deleteDurably(lastFailureFile());
    }

    public UpdateState readState() throws UpdateStateException {
        UpdateTransaction pending = readPending();
        CommittedUpdate committed = readCommitted();
        return new UpdateState(committed != null && committed.commits(pending) ? null : pending, committed,
            committed != null && committed.commits(pending));
    }

    public void writeAtomically(Path target, byte[] content) throws IOException {
        Path directory = parentOf(target);
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, target.getFileName() + ".", TEMPORARY_SUFFIX);
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                restrictToOwner(temporary);
                OutputStream output = Channels.newOutputStream(channel);
                output.write(content);
                output.flush();
                channel.force(true);
            }
            moveAtomically(temporary, target);
        } catch (IOException | RuntimeException e) {
            discard(temporary, e);
            throw e;
        }
        syncDirectory(directory);
        deleteStaleTemporaries(directory, target.getFileName().toString());
    }

    private static void deleteStaleTemporaries(Path directory, String targetName) {
        long staleBefore = System.currentTimeMillis() - STALE_TEMPORARY_MILLIS;
        String prefix = targetName + ".";
        DirectoryStream.Filter<Path> temporaries = entry -> {
            String name = entry.getFileName().toString();
            return name.startsWith(prefix) && name.endsWith(TEMPORARY_SUFFIX);
        };
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, temporaries)) {
            for (Path entry : entries) {
                deleteIfOlder(entry, staleBefore);
            }
        } catch (IOException | DirectoryIteratorException unlisted) {
            return;
        }
    }

    private static void deleteIfOlder(Path file, long staleBefore) {
        try {
            if (Files.getLastModifiedTime(file).toMillis() < staleBefore) {
                Files.deleteIfExists(file);
            }
        } catch (IOException undeletable) {
            return;
        }
    }

    public List<Path> deleteVersionsExcept(Set<ReleaseVersion> kept) {
        Path versions = root.resolve(VERSIONS);
        List<Path> remaining = new ArrayList<Path>();
        if (!Files.isDirectory(versions)) {
            return remaining;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(versions)) {
            for (Path entry : entries) {
                ReleaseVersion version = ReleaseVersion.tryParse(entry.getFileName().toString());
                if ((version == null || !kept.contains(version)) && !HostLocks.heldInThisProcess(entry) && !deletedTree(entry)) {
                    remaining.add(entry);
                }
            }
        } catch (IOException | DirectoryIteratorException unlisted) {
            remaining.add(versions);
        }
        return remaining;
    }

    private static boolean deletedTree(Path entry) {
        try {
            deleteTree(entry);
            return true;
        } catch (IOException undeletable) {
            return false;
        }
    }

    private static void discard(Path temporary, Exception failure) {
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException e) {
            failure.addSuppressed(e);
        }
    }

    @Nullable JsonFields read(Path file) throws UpdateStateException {
        byte[] content;
        try (InputStream input = Files.newInputStream(file)) {
            content = readAtMost(input, file);
        } catch (NoSuchFileException e) {
            return null;
        } catch (UpdateStateException e) {
            throw e;
        } catch (IOException e) {
            throw unusable(file, "could not be read (" + e.getMessage() + ")", e);
        }
        try {
            return new JsonFields(Json.readObject(content), file.getFileName().toString());
        } catch (IOException e) {
            throw unusable(file, "is not valid JSON (" + e.getMessage() + ")", e);
        }
    }

    UpdateStateException damaged(Path file, Exception problem) {
        return unusable(file, "is damaged (" + problem.getMessage() + ")", problem);
    }

    private UpdateStateException unusable(Path file, String problem, @Nullable Throwable cause) {
        return file.equals(pluginUpdateFile()) || file.equals(lastFailureFile())
            ? UpdateStateException.besideTheStart(file, problem, cause)
            : UpdateStateException.stoppingTheStart(file, problem, cause);
    }

    private byte[] readAtMost(InputStream input, Path file) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = input.read(chunk)) >= 0) {
            buffer.write(chunk, 0, read);
            if (buffer.size() > MAX_STATE_BYTES) {
                throw unusable(file, "is larger than " + MAX_STATE_BYTES + " bytes", null);
            }
        }
        return buffer.toByteArray();
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void deleteDurably(Path file) throws IOException {
        if (Files.deleteIfExists(file)) {
            syncDirectory(parentOf(file));
        }
    }

    static void restrictToOwner(Path file) {
        try {
            Files.setPosixFilePermissions(file, OWNER_ONLY);
        } catch (UnsupportedOperationException | IOException ignored) {
            return;
        }
    }

    private static Path parentOf(Path file) {
        Path parent = file.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IllegalArgumentException("An update state file needs a parent directory: " + file);
        }
        return parent;
    }

    private static void syncDirectory(Path directory) {
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | RuntimeException ignored) {
            return;
        }
    }

    static void deleteTree(Path path) throws IOException {
        if (Files.isDirectory(path) && !Files.isSymbolicLink(path)) {
            try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
                for (Path child : children) {
                    deleteTree(child);
                }
            }
        }
        Files.deleteIfExists(path);
    }
}
