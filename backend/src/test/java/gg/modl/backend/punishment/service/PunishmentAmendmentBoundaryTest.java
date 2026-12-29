package gg.modl.backend.punishment.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PunishmentAmendmentBoundaryTest {
    private static final Path SOURCES = Path.of("src", "main", "java");
    private static final Set<String> ALLOWED = Set.of(
        "gg/modl/backend/punishment/service/PunishmentAmendments.java",
        "gg/modl/backend/punishment/repository/PunishmentRepository.java",
        "gg/modl/backend/punishment/repository/JooqPunishmentRepository.java");

    @Test
    void everyModificationIsAppendedThroughPunishmentAmendments() throws IOException {
        assertThat(callersOfAppendModification()).isEmpty();
    }

    private static List<String> callersOfAppendModification() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(file -> file.toString().endsWith(".java"))
                .filter(file -> !ALLOWED.contains(SOURCES.relativize(file).toString().replace('\\', '/')))
                .filter(PunishmentAmendmentBoundaryTest::callsAppendModification)
                .map(Path::toString)
                .sorted()
                .toList();
        }
    }

    private static boolean callsAppendModification(Path file) {
        try {
            return Files.readString(file).contains(".appendModification(");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
