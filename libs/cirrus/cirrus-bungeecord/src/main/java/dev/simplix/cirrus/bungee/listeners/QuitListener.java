package dev.simplix.cirrus.bungee.listeners;

import dev.simplix.cirrus.common.service.AbstractPacketMenuBuildService;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

@RequiredArgsConstructor
public class QuitListener implements Listener {

    private final AbstractPacketMenuBuildService menuBuildService;

    @EventHandler
    public void onQuit(@NonNull PlayerDisconnectEvent event) {
        menuBuildService.forgetPlayer(event.getPlayer().getUniqueId());
    }
}
