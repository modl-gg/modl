package gg.modl.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RepositoryFilesTest {
    private static final Pattern PATH_LITERAL = Pattern.compile("(?:Path\\.of|Paths\\.get|new File)\\(\\s*\"([^\"]*)\"");
    private static final Pattern WAY_OUT_OF_THE_MODULE = Pattern.compile("\"(?:\\.\\.|user\\.dir)\"");
    private static final Set<Path> FOLDERS_OF_TESTS = Set.of(Path.of("src"), Path.of("build"));
    private static final Set<String> OWNERS_OF_OUTSIDE_PATHS = Set.of("RepositoryFiles.java", "TestServerCredentials.java");

    @Test
    void aFileGradleTracksIsFound() {
        assertThat(RepositoryFiles.path("docker-compose.yml")).isRegularFile();
    }

    @Test
    void aFileGradleDoesNotTrackIsRefused() {
        assertThatThrownBy(() -> RepositoryFiles.path("README.md")).hasMessageContaining("Add it there");
    }

    @Test
    void testsReachFilesOutsideTheirSourcesOnlyThroughTheTrackedList() throws IOException {
        try (Stream<Path> sources = Files.walk(Path.of("src", "test", "java"))) {
            assertThat(sources.filter(source -> source.toString().endsWith(".java"))
                .filter(source -> !OWNERS_OF_OUTSIDE_PATHS.contains(source.getFileName().toString()))
                .filter(source -> leavesTheSources(read(source))))
                .isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Path.of('..', 'Dockerfile')", "Path.of('../Dockerfile')", "root.resolve('..')", "new File('..')", "System.getProperty('user.dir')",
        "Path.of('').toAbsolutePath().getParent()", "Path.of('build.gradle.kts')", "Paths.get('./build.gradle.kts')"
    })
    void aPathOutsideTheSourcesIsNoticed(String code) {
        assertThat(leavesTheSources(code.replace('\'', '"'))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Path.of('src', 'main')", "Path.of('build/x.txt')", "Path.of('/data')", "Path.of('plugins/modl/setup-code.txt')"})
    void anyOtherPathIsAllowed(String code) {
        assertThat(leavesTheSources(code.replace('\'', '"'))).isFalse();
    }

    private static boolean leavesTheSources(String code) {
        return WAY_OUT_OF_THE_MODULE.matcher(code).find()
            || PATH_LITERAL.matcher(code).results().anyMatch(literal -> isOutsideTheSources(Path.of(literal.group(1))));
    }

    private static boolean isOutsideTheSources(Path path) {
        return !path.isAbsolute() && !FOLDERS_OF_TESTS.contains(path.getName(0)) && Files.exists(path.getName(0));
    }

    private static String read(Path source) {
        try {
            return Files.readString(source);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
