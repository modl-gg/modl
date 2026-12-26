package gg.modl.backend.backup;

import gg.modl.backend.infrastructure.disk.DurableFiles;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class BackupFiles {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String ARCHIVE_SUFFIX = ".zip";
    private static final String PARTIAL_PREFIX = ".modl-backup-";
    private static final String PARTIAL_SUFFIX = ".partial";
    private static final Duration PARTIAL_ABANDONED_AFTER = Duration.ofHours(1);
    private static final Pattern TIMESTAMP_NAME = Pattern.compile("\\d{8}-\\d{6}");

    private final Path directory;
    private final Clock clock;
    private final ZoneId zone;
    private final ArchiveDeletion deletion;

    public BackupFiles(Path directory, Clock clock, ZoneId zone) {
        this(directory, clock, zone, Files::deleteIfExists);
    }

    BackupFiles(Path directory, Clock clock, ZoneId zone, ArchiveDeletion deletion) {
        this.directory = directory.toAbsolutePath().normalize();
        this.clock = clock;
        this.zone = zone;
        this.deletion = deletion;
    }

    public static BackupFiles inServerTime(Path directory, Clock clock) {
        return new BackupFiles(directory, clock, ZoneId.systemDefault());
    }

    public Path directory() {
        return directory;
    }

    public ZoneId zone() {
        return zone;
    }

    public Path next(String prefix) {
        return directory.resolve(prefix + LocalDateTime.ofInstant(clock.instant(), zone).format(TIMESTAMP) + ARCHIVE_SUFFIX);
    }

    public List<Path> archives(String prefix) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files
                .filter(path -> isArchive(path, prefix))
                .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                .toList();
        }
    }

    public Optional<Instant> newestTime(String prefix) throws IOException {
        return archives(prefix).stream()
            .flatMap(archive -> writtenAt(archive, prefix).stream())
            .findFirst();
    }

    public List<NotRemoved> prune(String prefix, int retained, Set<Path> protectedArchives) {
        List<Path> expired;
        try {
            expired = removable(prefix, retained, protectedArchives);
        } catch (IOException e) {
            return List.of(new NotRemoved("Could not list the older backups in " + directory + ", so none was removed", e));
        }
        List<NotRemoved> notRemoved = new ArrayList<>();
        for (Path archive : expired) {
            try {
                delete(archive);
            } catch (IOException e) {
                notRemoved.add(new NotRemoved("Could not remove the older backup " + archive + "; delete it by hand", e));
            }
        }
        return List.copyOf(notRemoved);
    }

    List<Path> removable(String prefix, int retained, Set<Path> protectedArchives) throws IOException {
        List<Path> removable = new ArrayList<>();
        for (Path archive : archives(prefix).stream().skip(retained).toList()) {
            if (!isAnyOf(protectedArchives, archive)) {
                removable.add(archive);
            }
        }
        return List.copyOf(removable);
    }

    void delete(Path archive) throws IOException {
        deletion.delete(archive);
    }

    private static boolean isAnyOf(Set<Path> protectedArchives, Path archive) throws IOException {
        for (Path kept : protectedArchives) {
            if (kept.equals(archive) || (Files.exists(kept) && Files.isSameFile(kept, archive))) {
                return true;
            }
        }
        return false;
    }

    private Optional<Instant> writtenAt(Path archive, String prefix) {
        String name = archive.getFileName().toString();
        try {
            String timestamp = name.substring(prefix.length(), name.length() - ARCHIVE_SUFFIX.length());
            return Optional.of(LocalDateTime.parse(timestamp, TIMESTAMP).atZone(zone).toInstant());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    public static void writeAtomically(Path target, ArchiveWriter writer) throws IOException {
        Path absoluteTarget = target.toAbsolutePath();
        Path directory = Objects.requireNonNull(absoluteTarget.getParent(), "A backup file needs a parent directory");
        Files.createDirectories(directory);
        Path partial = Files.createTempFile(directory, PARTIAL_PREFIX, PARTIAL_SUFFIX);
        try {
            removeAbandonedPartials(partial);
            try (OutputStream output = Files.newOutputStream(partial)) {
                writer.writeTo(output);
            }
            DurableFiles.forceFile(partial);
            Files.move(partial, absoluteTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            DurableFiles.forceDirectory(directory);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    private static void removeAbandonedPartials(Path justCreated) throws IOException {
        Instant abandonedBefore = Files.getLastModifiedTime(justCreated).toInstant().minus(PARTIAL_ABANDONED_AFTER);
        List<Path> partials;
        try (Stream<Path> files = Files.list(justCreated.getParent())) {
            partials = files.filter(BackupFiles::isPartial).toList();
        }
        for (Path partial : partials) {
            if (!partial.equals(justCreated) && FileTrees.modifiedBefore(partial, abandonedBefore)) {
                Files.deleteIfExists(partial);
            }
        }
    }

    private static boolean isPartial(Path path) {
        String name = path.getFileName().toString();
        return name.startsWith(PARTIAL_PREFIX) && name.endsWith(PARTIAL_SUFFIX) && Files.isRegularFile(path);
    }

    private static boolean isArchive(Path path, String prefix) {
        String name = path.getFileName().toString();
        return name.startsWith(prefix) && name.endsWith(ARCHIVE_SUFFIX)
            && TIMESTAMP_NAME.matcher(name.substring(prefix.length(), name.length() - ARCHIVE_SUFFIX.length())).matches()
            && Files.isRegularFile(path);
    }

    public record NotRemoved(String description, IOException cause) {
    }
}
