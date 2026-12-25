package gg.modl.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.RepositoryFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class NoVendorSdkTest {
    private static final List<String> SDK_GROUPS = List.of(
        "com.google.genai", "com.openai", "com.anthropic", "dev.langchain4j", "org.springframework.ai");
    private static final List<String> FORBIDDEN = Stream.concat(SDK_GROUPS.stream(),
        Stream.of("LLMService", "AiApiKey", "settings/ai-key")).toList();
    private static final List<Path> BUILD_FILES = List.of(
        RepositoryFiles.path("gradle/libs.versions.toml"), RepositoryFiles.path("backend/build.gradle.kts"));

    @Test
    void theBackendTalksToProvidersOnlyThroughItsOwnClients() throws IOException {
        try (Stream<Path> sources = Files.walk(Path.of("src/main"))) {
            List<String> offenders = sources.filter(Files::isRegularFile)
                .filter(path -> path.toString().endsWith(".java") || path.toString().endsWith(".properties"))
                .filter(NoVendorSdkTest::mentionsForbiddenName)
                .map(Path::toString)
                .toList();

            assertThat(offenders).isEmpty();
        }
    }

    @Test
    void noVendorSdkIsDeclaredAsADependency() throws IOException {
        for (Path buildFile : BUILD_FILES) {
            String content = Files.readString(buildFile);

            assertThat(SDK_GROUPS).as(buildFile.toString()).noneMatch(content::contains);
        }
    }

    private static boolean mentionsForbiddenName(Path path) {
        try {
            String content = Files.readString(path);
            return FORBIDDEN.stream().anyMatch(content::contains);
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }
}
