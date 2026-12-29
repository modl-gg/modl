package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.ResolvedCategory;
import java.util.EnumSet;
import java.util.Set;

public enum EnforcementSlot {
    BAN,
    CHAT_MUTE,
    VOICE_MUTE;

    static Set<EnforcementSlot> heldBy(ResolvedCategory category, MuteChannels channels) {
        Set<EnforcementSlot> slots = EnumSet.noneOf(EnforcementSlot.class);
        if (category == ResolvedCategory.BAN) {
            slots.add(BAN);
        } else if (category == ResolvedCategory.MUTE) {
            if (channels.chat()) {
                slots.add(CHAT_MUTE);
            }
            if (channels.voice()) {
                slots.add(VOICE_MUTE);
            }
        }
        return slots;
    }
}
