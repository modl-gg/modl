package gg.modl.backend.player.service;

import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.dto.response.SyncInForceView;
import java.util.ArrayList;
import java.util.List;

final class InForceEntries {
    private InForceEntries() {
    }

    static SyncInForceView of(String minecraftUuid, String username, List<Delivered> delivered) {
        SimplePunishmentView ban = null;
        SimplePunishmentView chatMute = null;
        SimplePunishmentView voiceMute = null;
        List<SimplePunishmentView> mutes = new ArrayList<>();
        for (Delivered entry : delivered) {
            if (entry.enforced().holds(EnforcementSlot.BAN)) {
                ban = entry.view();
            }
            if (entry.enforced().holds(EnforcementSlot.CHAT_MUTE)) {
                chatMute = entry.view();
            }
            if (entry.enforced().holds(EnforcementSlot.VOICE_MUTE)) {
                voiceMute = entry.view();
            }
            if (entry.enforced().isMute()) {
                mutes.add(entry.view());
            }
        }
        return new SyncInForceView(minecraftUuid, username, ban, chatMute != null ? chatMute : voiceMute, voiceMute,
            List.copyOf(mutes));
    }

    record Delivered(EnforcedPunishmentChoice.Enforced enforced, SimplePunishmentView view) {
    }
}
