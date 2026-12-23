package gg.modl.backend.player.data.punishment;

import gg.modl.backend.settings.data.VoiceScope;
import java.util.Optional;

public record MuteChannels(boolean chat, boolean voice) {
    public static final MuteChannels NONE = new MuteChannels(false, false);

    public static MuteChannels covered(VoiceScope scope, Optional<Boolean> voiceChoice) {
        return new MuteChannels(scope.mutesChat(), scope == VoiceScope.VOICE || voiceChoice.orElse(scope.mutesVoiceByDefault()));
    }

    public MuteChannels enforcedWhen(boolean voiceMutesEnforced) {
        return voiceMutesEnforced ? this : new MuteChannels(chat, false);
    }

    public boolean any() {
        return chat || voice;
    }
}
