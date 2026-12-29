package gg.modl.backend.player.sync;

import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.enforcement.EnforcedPunishmentChoice;
import gg.modl.backend.punishment.enforcement.EnforcementSlot;
import java.util.ArrayList;
import java.util.List;

final class InForceEntries {
    private InForceEntries() {
    }

    static SyncInForceView of(String minecraftUuid, String username, List<Delivered> delivered) {
        SimplePunishmentView ban = null;
        List<SimplePunishmentView> mutes = new ArrayList<>();
        for (Delivered entry : delivered) {
            if (entry.enforced().holds(EnforcementSlot.BAN)) {
                ban = entry.view();
            }
            if (entry.enforced().isMute()) {
                mutes.add(entry.view());
            }
        }
        return new SyncInForceView(minecraftUuid, username, ban, List.copyOf(mutes));
    }

    record Delivered(EnforcedPunishmentChoice.Enforced enforced, SimplePunishmentView view) {
    }
}
