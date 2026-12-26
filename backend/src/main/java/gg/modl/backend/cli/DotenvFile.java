package gg.modl.backend.cli;

import gg.modl.backend.infrastructure.config.BlankModlVariableFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class DotenvFile {
    private static final String FILE_NAME = ".env";

    private DotenvFile() {
    }

    public static Map<String, Object> fromWorkingDirectory() {
        return from(Path.of(""));
    }

    static Map<String, Object> from(Path directory) {
        Map<String, Object> entries = new LinkedHashMap<>();
        DotenvParser.parse(read(directory.resolve(FILE_NAME))).forEach((name, value) -> {
            if (!BlankModlVariableFilter.isBlankModlVariable(name, value)) {
                entries.put(name, value);
            }
        });
        return entries;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return "";
        } catch (IOException e) {
            throw InvalidDotenvException.unreadable(e);
        }
    }
}
