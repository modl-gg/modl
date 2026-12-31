package gg.modl.backend.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StorageKeyMentionsTest {
    private static final String KEY = "modl_instance/tickets/T-1/0b7f7a44-shot_1.png";

    @Test
    void aKeyIsFoundInLinksMarkdownAndJson() {
        assertThat(found("/v1/storage/objects/" + KEY)).containsExactly(KEY);
        assertThat(found("https://cdn.example.com/bucket/" + KEY + "?download=true")).containsExactly(KEY);
        assertThat(found("**Proof:** [shot](/v1/storage/objects/" + KEY + ")")).containsExactly(KEY);
        assertThat(found("[{\"url\":\"/v1/storage/objects/" + KEY + "\",\"fileName\":\"shot.png\"}]")).containsExactly(KEY);
    }

    @Test
    void punctuationBehindALinkIsTriedWithAndWithoutIt() {
        assertThat(found("See /v1/storage/objects/" + KEY + ".")).containsExactly(KEY + ".", KEY);
    }

    @Test
    void everyKeyOfATextIsFound() {
        assertThat(found(KEY + " and modl_instance/evidence/b.mp4")).containsExactly(KEY, "modl_instance/evidence/b.mp4");
    }

    @Test
    void otherTextHasNone() {
        assertThat(found("https://i.example.com/shot.png modl_instance")).isEmpty();
    }

    @Test
    void textsThatAreMissingAndNamesLongerThanAKeyAreSkipped() {
        String longest = "modl_instance/" + "a".repeat(512 - "modl_instance/".length());

        assertThat(StorageKeyMentions.in(Stream.of(null, longest, longest + "a"))).containsExactly(longest);
        assertThat(found("modl_instance/")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {".", "a.", "modl_instance/", "modl_instance/. ", "modl_instance", "/"})
    void aHostileTextIsReadOnce(String repeated) {
        String text = "modl_instance/" + repeated.repeat(2_000_000 / repeated.length()) + "a";

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> found(text));
    }

    private static Set<String> found(String text) {
        return StorageKeyMentions.in(Stream.of(text));
    }
}
