package dev.simplix.cirrus.spigot.listener;

import dev.simplix.cirrus.common.service.AbstractPacketMenuBuildService;
import lombok.RequiredArgsConstructor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

@RequiredArgsConstructor
public class SpigotQuitListener implements Listener {

    private final AbstractPacketMenuBuildService menuBuildService;

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        menuBuildService.forgetPlayer(event.getPlayer().getUniqueId());
    }
}
