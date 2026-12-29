package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.voice.settings.VoiceMutePolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MuteChannelRules {
    private final PlayerStatusCalculator statusCalculator;
    private final VoiceMutePolicy voiceMutePolicy;

    public MuteChannelResolver forRequest(PunishmentTypeLookup types) {
        return new MuteChannelResolver(statusCalculator, types, voiceMutePolicy.voiceMutesEnforced());
    }
}
