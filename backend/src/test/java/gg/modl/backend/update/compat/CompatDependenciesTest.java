package gg.modl.backend.update.compat;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CompatDependenciesTest {
    private static final Path COMPAT = Path.of("src", "main", "java", "gg", "modl", "backend", "update", "compat");
    private static final List<String> BUILT_ON_COMPAT = List.of("import gg.modl.backend.network.", "import gg.modl.backend.server.connection.");

    @Test
    void theVersionCheckDoesNotDependOnThePackagesBuiltOnIt() throws IOException {
        try (Stream<Path> sources = Files.list(COMPAT)) {
            List<Path> files = sources.toList();
            assertThat(files).isNotEmpty().allSatisfy(file ->
                assertThat(Files.readAllLines(file)).noneMatch(line -> BUILT_ON_COMPAT.stream().anyMatch(line::startsWith)));
        }
    }
}
