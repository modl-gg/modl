package gg.modl.minecraft.core.voice;

import gg.modl.proto.modl.v1.VoiceExemptionsEvent;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;

public interface MemberVoiceSink {
    void roster(VoiceMuteRosterEvent event);

    void exemptions(VoiceExemptionsEvent event);
}
