package gg.modl.backend.instance.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SetupCodeFileTest {
    @TempDir
    Path workingDirectory;

    @TempDir
    Path dataDirectory;

    @Test
    void aFileInsideTheWorkingDirectoryIsNamedRelativelyEverywhere() throws IOException {
        SetupCodeFile file = codeFileAt(workingDirectory.resolve("plugins/modl/setup-code.txt"));

        assertThat(file.write("modl setup code: ABCD-EFGH\n")).contains(Path.of("plugins/modl/setup-code.txt").toString());
        assertThat(Files.readString(workingDirectory.resolve("plugins/modl/setup-code.txt"))).isEqualTo("modl setup code: ABCD-EFGH\n");
    }

    @Test
    void aFileOutsideTheWorkingDirectoryIsShownInFullOnTheConsole(@TempDir Path elsewhere) {
        SetupCodeFile file = codeFileAt(elsewhere.resolve("setup-code.txt"));

        assertThat(file.write("code")).contains(elsewhere.resolve("setup-code.txt").toAbsolutePath().normalize().toString());
    }

    @Test
    void theFileIsReadableOnlyByItsOwner() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        SetupCodeFile file = codeFileAt(workingDirectory.resolve("setup-code.txt"));

        file.write("code");

        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(workingDirectory.resolve("setup-code.txt"))))
            .isEqualTo("rw-------");
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(dataDirectory.resolve(SetupCodeFileRecord.FILE_NAME))))
            .isEqualTo("rw-------");
    }

    @Test
    void rewritingReplacesTheFileAndLeavesNoTemporaryFilesBehind() throws IOException {
        SetupCodeFile file = codeFileAt(workingDirectory.resolve("setup-code.txt"));

        file.write("first");
        file.write("second");

        assertThat(Files.readString(workingDirectory.resolve("setup-code.txt"))).isEqualTo("second");
        assertThat(entries(workingDirectory)).containsExactly("setup-code.txt");
        assertThat(entries(dataDirectory)).containsExactly(SetupCodeFileRecord.FILE_NAME);
    }

    @Test
    void deletingRemovesTheFileAndItsRecord() throws IOException {
        SetupCodeFile file = codeFileAt(workingDirectory.resolve("setup-code.txt"));
        file.write("code");

        file.delete();

        assertThat(Files.exists(workingDirectory.resolve("setup-code.txt"))).isFalse();
        assertThat(entries(dataDirectory)).isEmpty();
    }

    @Test
    void writingAtANewLocationRemovesTheCodeFileOfTheEarlierLocation() throws IOException {
        Path earlier = dataDirectory.resolve("setup-code.txt");
        Path configured = dataDirectory.resolve("custom/code.txt");
        codeFileAt(earlier).write("modl setup code: 8BWY-ZEDS\n");

        codeFileAt(configured).write("modl setup code: RWHP-52B3\n");

        assertThat(Files.exists(earlier)).isFalse();
        assertThat(Files.readString(configured)).isEqualTo("modl setup code: RWHP-52B3\n");
    }

    @Test
    void returningToTheDefaultLocationRemovesTheConfiguredFile() throws IOException {
        Path configured = dataDirectory.resolve("custom/code.txt");
        Path defaultLocation = dataDirectory.resolve("setup-code.txt");
        codeFileAt(configured).write("modl setup code: RWHP-52B3\n");

        codeFileAt(defaultLocation).write("modl setup code: 7KQM-X2PA\n");

        assertThat(Files.exists(configured)).isFalse();
        assertThat(Files.exists(defaultLocation)).isTrue();
    }

    @Test
    void deletingAfterTheLocationChangedRemovesTheEarlierFileToo() throws IOException {
        Path earlier = dataDirectory.resolve("custom/code.txt");
        Path configured = dataDirectory.resolve("setup-code.txt");
        codeFileAt(earlier).write("modl setup code: RWHP-52B3\n");

        codeFileAt(configured).delete();

        assertThat(Files.exists(earlier)).isFalse();
        assertThat(entries(dataDirectory)).containsExactly("custom");
    }

    @Test
    void anEarlierFileThatSomeoneChangedIsLeftAlone() throws IOException {
        Path earlier = dataDirectory.resolve("setup-code.txt");
        codeFileAt(earlier).write("modl setup code: 8BWY-ZEDS\n");
        Files.writeString(earlier, "my own notes\n");

        codeFileAt(dataDirectory.resolve("custom/code.txt")).write("modl setup code: RWHP-52B3\n");

        assertThat(Files.readString(earlier)).isEqualTo("my own notes\n");
    }

    @Test
    void aMalformedRecordIsIgnored() throws IOException {
        Path victim = Files.writeString(workingDirectory.resolve("important.txt"), "keep");
        Files.writeString(dataDirectory.resolve(SetupCodeFileRecord.FILE_NAME), victim + "\nnot-a-hash\n");

        codeFileAt(dataDirectory.resolve("setup-code.txt")).write("code");

        assertThat(Files.readString(victim)).isEqualTo("keep");
    }

    @Test
    void anUnwritableLocationReportsNoFileInsteadOfFailing() throws IOException {
        Path blocker = Files.writeString(workingDirectory.resolve("blocker"), "not a directory");
        SetupCodeFile file = codeFileAt(blocker.resolve("setup-code.txt"));

        assertThat(file.write("code")).isEmpty();
    }

    @Test
    void anUnwritableLocationStillRemovesTheEarlierCode() throws IOException {
        Path earlier = dataDirectory.resolve("setup-code.txt");
        codeFileAt(earlier).write("modl setup code: 8BWY-ZEDS\n");
        Path blocker = Files.writeString(workingDirectory.resolve("blocker"), "not a directory");

        codeFileAt(blocker.resolve("setup-code.txt")).write("modl setup code: RWHP-52B3\n");

        assertThat(Files.exists(earlier)).isFalse();
    }

    private SetupCodeFile codeFileAt(Path path) {
        return new SetupCodeFile(path, dataDirectory, workingDirectory);
    }

    private static List<String> entries(Path directory) throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.map(entry -> entry.getFileName().toString()).toList();
        }
    }
}
