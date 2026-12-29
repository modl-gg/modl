package gg.modl.backend.replay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ReplayReferenceUtilTest {
    private static final String PLAYER = "3f8c9c5a-6b6e-4f2c-9b7f-1a2b3c4d5e6f";

    @ParameterizedTest
    @ValueSource(strings = {PLAYER, " 3F8C9C5A-6B6E-4F2C-9B7F-1A2B3C4D5E6F ", "3f8c9c5a6b6e4f2c9b7f1a2b3c4d5e6f"})
    void everyWrittenFormOfAPlayerUuidIsStoredTheSameWay(String value) {
        assertThat(ReplayReferenceUtil.requireValidUuid(value)).isEqualTo(PLAYER);
        assertThat(ReplayReferenceUtil.validUuidIfPresent(value)).isEqualTo(PLAYER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "1-1-1-1-1"})
    void aTextThatIsNoUuidIsRefused(String value) {
        assertThatThrownBy(() -> ReplayReferenceUtil.requireValidUuid(value)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> ReplayReferenceUtil.validUuidIfPresent(value)).isInstanceOf(ValidationException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void onlyAnOptionalUuidMayBeMissing(String value) {
        assertThat(ReplayReferenceUtil.validUuidIfPresent(value)).isNull();
        assertThatThrownBy(() -> ReplayReferenceUtil.requireValidUuid(value)).isInstanceOf(ValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://clips.example.com/a", " HTTP://clips.example.com/watch?id=7 ", "https://panel.example.com/replay/token",
        "https://clips.example.com", "https://replays.example.com/replay?id=abc"})
    void aWebAddressIsAWebLink(String value) {
        assertThat(ReplayReferenceUtil.webLink(value)).contains(value.trim());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "replay-1", "/replay?id=replay-1", "javascript:alert(1)",
        "ftp://clips.example.com/a", "https:clips", "https://clips.example.com/a b"})
    void everythingElseIsNoWebLink(String value) {
        assertThat(ReplayReferenceUtil.webLink(value)).isEmpty();
    }
}
