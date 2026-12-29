package gg.modl.backend.player.sync;

import gg.modl.backend.punishment.dto.response.SimplePunishmentView;

public record SyncPunishmentEntry(
    String minecraftUuid,
    String username,
    SimplePunishmentView punishment
) {
}
