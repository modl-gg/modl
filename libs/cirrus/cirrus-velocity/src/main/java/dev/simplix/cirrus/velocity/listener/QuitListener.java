package dev.simplix.cirrus.velocity.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import dev.simplix.cirrus.common.service.AbstractPacketMenuBuildService;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class QuitListener {

    private final AbstractPacketMenuBuildService menuBuildService;

    @Subscribe
    public void onQuit(DisconnectEvent event) {
        menuBuildService.forgetPlayer(event.getPlayer().getUniqueId());
    }
}
