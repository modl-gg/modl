package gg.modl.backend.instance.setup;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.infrastructure.disk.DurableFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class SetupCodeFile {
    static final String DEFAULT_FILE_NAME = "setup-code.txt";
    private static final long MAXIMUM_CODE_FILE_BYTES = 8192;

    private final Path path;
    private final Path workingDirectory;
    private final SetupCodeFileRecord record;

    @Autowired
    public SetupCodeFile(SetupProperties setupProperties, DataDirectoryProperties dataDirectoryProperties) {
        this(setupProperties.configuredCodeFile().map(Path::of).orElseGet(() -> dataDirectoryProperties.root().resolve(DEFAULT_FILE_NAME)),
            dataDirectoryProperties.root(), Path.of("").toAbsolutePath());
    }

    SetupCodeFile(Path path, Path dataDirectory, Path workingDirectory) {
        this.path = path.toAbsolutePath().normalize();
        this.workingDirectory = workingDirectory.toAbsolutePath().normalize();
        this.record = new SetupCodeFileRecord(dataDirectory.toAbsolutePath().normalize());
    }

    public Optional<String> write(String content) {
        retireEarlierLocation();
        try {
            DurableFiles.writeOwnerOnly(path, content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            log.warn("Could not write the setup code file {}: {}", path, e.getMessage());
            return Optional.empty();
        }
        record.remember(WrittenCodeFile.of(path, content));
        return Optional.of(displayPath());
    }

    public void delete() {
        deleteQuietly(path);
        retireEarlierLocation();
        record.forget();
    }

    private void retireEarlierLocation() {
        record.read()
            .filter(written -> !written.isAt(path))
            .filter(this::stillHoldsWrittenCode)
            .map(WrittenCodeFile::path)
            .ifPresent(this::deleteQuietly);
    }

    private boolean stillHoldsWrittenCode(WrittenCodeFile written) {
        Path earlier = written.path();
        try {
            return Files.isRegularFile(earlier, LinkOption.NOFOLLOW_LINKS)
                && Files.size(earlier) <= MAXIMUM_CODE_FILE_BYTES
                && written.holds(Files.readString(earlier, StandardCharsets.UTF_8));
        } catch (IOException | SecurityException e) {
            log.warn("Could not read the earlier setup code file {}: {}", earlier, e.getMessage());
            return false;
        }
    }

    private void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            log.warn("Could not delete the setup code file {}: {}", file, e.getMessage());
        }
    }

    private String displayPath() {
        return path.startsWith(workingDirectory) ? relativePath() : path.toString();
    }

    private String relativePath() {
        return workingDirectory.relativize(path).toString();
    }
}
