package gg.modl.backend.ai.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.model.AiModelInfo;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ListedModelsTest {
    @ParameterizedTest(name = "{0} is found as {1}")
    @CsvSource({
        "gemini-x, gemini-x",
        "models/gemini-x, gemini-x",
        "llama3, llama3:latest",
        "claude-x, claude-x-20260301",
        "vendor/model:free, vendor/model"
    })
    void aConfiguredModelIsFoundUnderItsListedName(String configured, String listed) {
        assertThat(find(configured, "other", listed)).contains(listed);
    }

    @Test
    void aListedPrefixIsIgnoredToo() {
        assertThat(find("gemini-x", "models/gemini-x")).contains("models/gemini-x");
    }

    @Test
    void theExactNameWinsOverEveryAlias() {
        assertThat(find("llama3", "llama3:latest", "llama3-20260301", "llama3")).contains("llama3");
    }

    @Test
    void theNewestSnapshotIsTaken() {
        assertThat(find("claude-x", "claude-x-20260301", "claude-x-20261101", "claude-x-20251231")).contains("claude-x-20261101");
    }

    @ParameterizedTest
    @CsvSource({"model-1, model-10", "model-1, model-1-mini", "model, model-2026030", "model:free, model:paid"})
    void anotherModelIsNeverTaken(String configured, String listed) {
        assertThat(find(configured, listed)).isEmpty();
    }

    private static Optional<String> find(String configured, String... listed) {
        return ListedModels.find(Stream.of(listed).map(id -> new AiModelInfo(id, null, true, false, null, null, null)).toList(), configured)
            .map(AiModelInfo::id);
    }
}
