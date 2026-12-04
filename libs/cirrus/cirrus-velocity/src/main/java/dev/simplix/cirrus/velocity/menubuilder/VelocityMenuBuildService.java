package dev.simplix.cirrus.velocity.menubuilder;

import dev.simplix.cirrus.common.service.ProxyMenuBuildService;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class VelocityMenuBuildService extends ProxyMenuBuildService {

    @Override
    protected UUID getPlayerUuid(CirrusPlayerWrapper playerWrapper) {
        return playerWrapper.uuid();
    }
}
