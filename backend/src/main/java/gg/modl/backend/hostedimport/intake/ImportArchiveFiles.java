package gg.modl.backend.hostedimport.intake;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.infrastructure.disk.DiskSpaceFloor;
import gg.modl.backend.infrastructure.disk.DurableFiles;
import gg.modl.backend.infrastructure.util.DigestUtils;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ImportArchiveFiles {
    private static final String DIRECTORY = "imports";
    private static final String SUFFIX = ".zip";
    private static final Pattern IMPORT_ID = Pattern.compile("[0-9a-f-]{36}");
    private static final int BUFFER = 64 * 1024;

    private final Path directory;
    private final DiskSpaceFloor diskSpaceFloor;

    @Autowired
    public ImportArchiveFiles(DataDirectoryProperties dataDirectory) {
        this(dataDirectory.root().resolve(DIRECTORY), DiskSpaceFloor.DEFAULT);
    }

    ImportArchiveFiles(Path directory, DiskSpaceFloor diskSpaceFloor) {
        this.directory = directory;
        this.diskSpaceFloor = diskSpaceFloor;
    }

    public Path pathOf(String importId) {
        if (!IMPORT_ID.matcher(importId).matches()) {
            throw new IllegalArgumentException("Not an import id");
        }
        return directory.resolve(importId + SUFFIX);
    }

    public void create(String importId) {
        Path file = pathOf(importId);
        try {
            DurableFiles.createOwnerOnlyDirectories(directory);
            Files.deleteIfExists(file);
            DurableFiles.createOwnerOnlyFile(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public long append(String importId, long offset, InputStream body, long length) {
        try (FileChannel channel = FileChannel.open(pathOf(importId), StandardOpenOption.WRITE)) {
            if (channel.size() < offset) {
                throw new ImportFailure(ImportReason.ARCHIVE_INCOMPLETE);
            }
            channel.truncate(offset);
            channel.position(offset);
            byte[] buffer = new byte[BUFFER];
            long written = 0;
            while (written < length) {
                int read = body.read(buffer, 0, (int) Math.min(buffer.length, length - written));
                if (read < 0) {
                    break;
                }
                writeFully(channel, ByteBuffer.wrap(buffer, 0, read));
                written += read;
            }
            force(channel);
            return written;
        } catch (NoSuchFileException e) {
            throw new ImportFailure(ImportReason.ARCHIVE_MISSING, e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeFully(FileChannel channel, ByteBuffer chunk) {
        try {
            while (chunk.hasRemaining()) {
                channel.write(chunk);
            }
        } catch (IOException e) {
            throw new ImportFailure(ImportReason.DISK_SPACE, e);
        }
    }

    private void force(FileChannel channel) {
        try {
            channel.force(false);
        } catch (IOException e) {
            throw new ImportFailure(ImportReason.DISK_SPACE, e);
        }
    }

    public boolean exists(String importId) {
        return Files.isRegularFile(pathOf(importId));
    }

    public long size(String importId) {
        try {
            return Files.size(pathOf(importId));
        } catch (IOException e) {
            throw unreadable(e);
        }
    }

    public void truncate(String importId, long size) {
        try (FileChannel channel = FileChannel.open(pathOf(importId), StandardOpenOption.WRITE)) {
            channel.truncate(size);
            channel.force(false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String sha256(String importId, BooleanSupplier stopRequested) {
        MessageDigest digest = DigestUtils.sha256();
        try (InputStream input = Files.newInputStream(pathOf(importId))) {
            byte[] buffer = new byte[BUFFER];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (stopRequested.getAsBoolean()) {
                    throw new ImportFailure(ImportReason.CANCELLED);
                }
                digest.update(buffer, 0, read);
            }
        } catch (IOException e) {
            throw unreadable(e);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static ImportFailure unreadable(IOException failure) {
        return new ImportFailure(
            failure instanceof NoSuchFileException ? ImportReason.ARCHIVE_MISSING : ImportReason.ARCHIVE_DAMAGED, failure);
    }

    public void delete(String importId) {
        Path file = pathOf(importId);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("The import archive {} could not be deleted", file, e);
        }
    }

    public long shortfall(long incomingBytes) {
        try {
            return diskSpaceFloor.shortfall(fileStore(), incomingBytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public long availableBytes() {
        try {
            return diskSpaceFloor.writableBytes(fileStore());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private FileStore fileStore() throws IOException {
        DurableFiles.createOwnerOnlyDirectories(directory);
        return Files.getFileStore(directory);
    }

    public List<String> archives() {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(path -> path.getFileName().toString())
                .filter(name -> name.endsWith(SUFFIX))
                .map(name -> name.substring(0, name.length() - SUFFIX.length()))
                .filter(id -> IMPORT_ID.matcher(id).matches())
                .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
