package dev.simplix.cirrus.spigot.menubuilder;

import dev.simplix.cirrus.common.service.AbstractPacketMenuBuildService;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.spigot.SpigotScheduler;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bukkit.entity.Player;

@Slf4j
@RequiredArgsConstructor
public class SpigotMenuBuildService extends AbstractPacketMenuBuildService {

    private final SpigotScheduler scheduler;

    @Override
    public void resyncPlayerInventory(UUID playerUuid, Object playerHandle) {
        if (playerHandle instanceof Player) {
            Player player = (Player) playerHandle;
            scheduler.run(player, player::updateInventory);
        }
    }

    @Override
    protected UUID getPlayerUuid(CirrusPlayerWrapper playerWrapper) {
        return playerWrapper.uuid();
    }
}
