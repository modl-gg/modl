package gg.modl.backend.infrastructure.disk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DurableFilesTest {
    @TempDir
    Path directory;

    @Test
    void anOwnerOnlyFileReplacesTheOldOneAndIsReadableByItsOwnerAlone() throws IOException {
        Path target = Files.writeString(directory.resolve("secret.json"), "old");
        if (isPosix()) {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-r--r--"));
        }

        DurableFiles.writeOwnerOnly(target, bytes("new"));

        assertThat(target).hasContent("new");
        assertThat(temporaryOf(target)).doesNotExist();
        assumeTrue(isPosix());
        assertThat(modeOf(target)).isEqualTo("rw-------");
    }

    @Test
    void theFolderOfAnOwnerOnlyFileIsCreated() throws IOException {
        Path target = directory.resolve("new/folder/secret.json");

        DurableFiles.writeOwnerOnly(target, bytes("content"));

        assertThat(target).hasContent("content");
    }

    @Test
    void aTemporaryLeftByAnInterruptedWriteIsReplacedAndGone() throws IOException {
        Path target = directory.resolve("secret.json");
        Path leftover = Files.writeString(temporaryOf(target), "a much longer unfinished content");
        if (isPosix()) {
            Files.setPosixFilePermissions(leftover, PosixFilePermissions.fromString("rw-r--r--"));
        }

        DurableFiles.writeOwnerOnly(target, bytes("content"));

        assertThat(target).hasContent("content");
        assertThat(leftover).doesNotExist();
        assumeTrue(isPosix());
        assertThat(modeOf(target)).isEqualTo("rw-------");
    }

    @Test
    void aFailedReplacementKeepsTheOldContentAndLeavesNoTemporary() throws IOException {
        Path target = Files.createDirectory(directory.resolve("occupied"));
        Path kept = Files.writeString(target.resolve("kept"), "old");

        assertThatThrownBy(() -> DurableFiles.writeOwnerOnly(target, bytes("new"))).isInstanceOf(IOException.class);

        assertThat(kept).hasContent("old");
        assertThat(temporaryOf(target)).doesNotExist();
    }

    @Test
    void replaceMovesTheSourceOverTheTarget() throws IOException {
        Path source = Files.writeString(directory.resolve("source"), "new");
        Path target = Files.writeString(directory.resolve("target"), "old");

        DurableFiles.replace(source, target);

        assertThat(target).hasContent("new");
        assertThat(source).doesNotExist();
    }

    @Test
    void aNewOwnerOnlyFileIsNeverAnExistingOne() throws IOException {
        Path file = directory.resolve("archive.zip");

        DurableFiles.createOwnerOnlyFile(file);

        assertThatThrownBy(() -> DurableFiles.createOwnerOnlyFile(file)).isInstanceOf(FileAlreadyExistsException.class);
    }

    private static Path temporaryOf(Path target) {
        return target.resolveSibling(target.getFileName() + ".tmp");
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String modeOf(Path file) throws IOException {
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(file));
    }

    private boolean isPosix() {
        return directory.getFileSystem().supportedFileAttributeViews().contains("posix");
    }
}
