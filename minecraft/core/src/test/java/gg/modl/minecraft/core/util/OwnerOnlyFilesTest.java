package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OwnerOnlyFilesTest {
    @TempDir
    Path folder;

    @Test
    void directoriesAndFilesAreReadableOnlyByTheOwner() throws IOException {
        assumeTrue(Files.getFileStore(folder).supportsFileAttributeView(PosixFileAttributeView.class));
        Path directory = OwnerOnlyFiles.createDirectories(folder.resolve("replays").resolve("nested"));
        Path file = directory.resolve("one.partial");
        try (OutputStream out = OwnerOnlyFiles.createFile(file)) {
            out.write(1);
        }

        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(directory)));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertEquals(1, Files.size(file));
    }

    @Test
    void aWrittenFileHoldsTheContentAndIsReadableOnlyByTheOwner() throws IOException {
        Path file = folder.resolve("connection.yml");

        OwnerOnlyFiles.write(file, new byte[]{1, 2, 3});

        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(file));
        if (Files.getFileStore(folder).supportsFileAttributeView(PosixFileAttributeView.class)) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        }
        assertThrows(FileAlreadyExistsException.class, () -> OwnerOnlyFiles.write(file, new byte[]{4}));
    }

    @Test
    void aReplacedFileBecomesReadableOnlyByTheOwner() throws IOException {
        assumeTrue(Files.getFileStore(folder).supportsFileAttributeView(PosixFileAttributeView.class));
        Path file = Files.write(folder.resolve("staff-mode-returns.txt"), new byte[]{1});
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));

        OwnerOnlyFiles.replace(file, new byte[]{2, 3});

        assertArrayEquals(new byte[]{2, 3}, Files.readAllBytes(file));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertFalse(Files.exists(folder.resolve("staff-mode-returns.txt.tmp")));
    }

    @Test
    void aNewReplacedFileIsReadableOnlyByTheOwner() throws IOException {
        Path file = folder.resolve("nested").resolve("record");

        OwnerOnlyFiles.replace(file, new byte[]{4});

        assertArrayEquals(new byte[]{4}, Files.readAllBytes(file));
        if (Files.getFileStore(folder).supportsFileAttributeView(PosixFileAttributeView.class)) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        }
    }

    @Test
    void anExistingFileIsNeverReused() throws IOException {
        Path file = Files.write(folder.resolve("taken"), new byte[]{1});

        assertThrows(FileAlreadyExistsException.class, () -> OwnerOnlyFiles.createFile(file).close());
    }
}
