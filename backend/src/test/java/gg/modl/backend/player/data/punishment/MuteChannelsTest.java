package gg.modl.backend.player.data.punishment;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.settings.data.VoiceScope;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MuteChannelsTest {
    @ParameterizedTest
    @CsvSource({
        "CHAT, , true, false",
        "CHAT, true, true, true",
        "CHAT, false, true, false",
        "CHAT_AND_VOICE, , true, true",
        "CHAT_AND_VOICE, false, true, false",
        "CHAT_AND_VOICE, true, true, true",
        "VOICE, , false, true",
        "VOICE, false, false, true"
    })
    void theScopeAndTheToggleDecideTheChannels(VoiceScope scope, Boolean override, boolean chat, boolean voice) {
        assertThat(MuteChannels.resolve(scope, Optional.ofNullable(override), true)).isEqualTo(new MuteChannels(chat, voice));
    }

    @Test
    void voiceMutesSwitchedOffLeaveOnlyChat() {
        assertThat(MuteChannels.resolve(VoiceScope.CHAT_AND_VOICE, Optional.of(true), false))
            .isEqualTo(new MuteChannels(true, false));
        assertThat(MuteChannels.resolve(VoiceScope.VOICE, Optional.empty(), false)).isEqualTo(MuteChannels.NONE);
    }

    @Test
    void existingMutesWithoutAScopeMuteChatAndVoice() {
        assertThat(MuteChannels.resolve(VoiceScope.DEFAULT, Optional.empty(), true)).isEqualTo(new MuteChannels(true, true));
    }
}
