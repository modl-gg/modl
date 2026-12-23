package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.VoiceScope;
import gg.modl.backend.voice.settings.VoiceMutePolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MuteChannelRules {
    private final PlayerStatusCalculator statusCalculator;
    private final VoiceMutePolicy voiceMutePolicy;

    public MuteChannels of(Punishment punishment, PunishmentTypeLookup types) {
        if (statusCalculator.getEffectiveCategory(punishment) != ResolvedCategory.MUTE) {
            return MuteChannels.NONE;
        }
        PunishmentType type = types.live(punishment.getTypeOrdinal());
        VoiceScope scope = type != null ? type.voiceScope() : VoiceScope.DEFAULT;
        return MuteChannels.resolve(scope, punishment.data().voiceMuteOverride(), voiceMutePolicy.voiceMutesEnforced());
    }
}
