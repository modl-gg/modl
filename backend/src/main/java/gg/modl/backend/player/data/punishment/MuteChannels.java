package gg.modl.backend.player.data.punishment;

import gg.modl.backend.settings.data.VoiceScope;
import java.util.Optional;

public record MuteChannels(boolean chat, boolean voice) {
    public static final MuteChannels NONE = new MuteChannels(false, false);

    public static MuteChannels resolve(VoiceScope scope, Optional<Boolean> voiceOverride, boolean voiceMutesEnforced) {
        boolean voice = scope == VoiceScope.VOICE || voiceOverride.orElse(scope.mutesVoiceByDefault());
        return new MuteChannels(scope.mutesChat(), voice && voiceMutesEnforced);
    }

    public boolean any() {
        return chat || voice;
    }
}
