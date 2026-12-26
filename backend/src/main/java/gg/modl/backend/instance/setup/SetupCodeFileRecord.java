package gg.modl.backend.instance.setup;

import gg.modl.backend.infrastructure.disk.DurableFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class SetupCodeFileRecord {
    static final String FILE_NAME = ".setup-code-location";
    private static final long MAXIMUM_RECORD_BYTES = 8192;
    private static final Pattern SHA_256_HEX = Pattern.compile("[0-9a-f]{64}");

    private final Path file;

    SetupCodeFileRecord(Path dataDirectory) {
        this.file = dataDirectory.resolve(FILE_NAME);
    }

    Optional<WrittenCodeFile> read() {
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAXIMUM_RECORD_BYTES) {
                return Optional.empty();
            }
            return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException | SecurityException e) {
            log.warn("Could not read the setup code file record {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    void remember(WrittenCodeFile written) {
        try {
            String location = written.path() + "\n" + written.contentSha256() + "\n";
            DurableFiles.writeOwnerOnly(file, location.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            log.warn("Could not record the setup code file location in {}: {}", file, e.getMessage());
        }
    }

    void forget() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            log.warn("Could not delete the setup code file record {}: {}", file, e.getMessage());
        }
    }

    private static Optional<WrittenCodeFile> parse(List<String> lines) {
        if (lines.size() != 2 || !SHA_256_HEX.matcher(lines.get(1)).matches()) {
            return Optional.empty();
        }
        return absolutePath(lines.get(0)).map(path -> new WrittenCodeFile(path, lines.get(1)));
    }

    private static Optional<Path> absolutePath(String text) {
        try {
            Path path = Path.of(text);
            return path.isAbsolute() && path.equals(path.normalize()) ? Optional.of(path) : Optional.empty();
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }
}
