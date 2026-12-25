package gg.modl.backend.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

public final class RepositoryFiles {
    private static final String LIST = "repository-files.txt";
    private static final Path REPOSITORY_ROOT = Path.of("..");
    private static final List<String> TRACKED_BY_GRADLE = readList();

    private RepositoryFiles() {
    }

    public static Path path(String file) {
        if (!TRACKED_BY_GRADLE.contains(file)) {
            throw new IllegalArgumentException(file + " is not in " + LIST
                + ", so Gradle would keep an old test result after the file changes. Add it there.");
        }
        return REPOSITORY_ROOT.resolve(file);
    }

    private static List<String> readList() {
        try (InputStream list = RepositoryFiles.class.getResourceAsStream(LIST)) {
            if (list == null) {
                throw new IllegalStateException(LIST + " is missing from the test resources");
            }
            return new String(list.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + LIST, e);
        }
    }
}
