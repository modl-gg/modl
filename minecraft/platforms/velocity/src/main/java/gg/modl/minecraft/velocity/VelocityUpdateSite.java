package gg.modl.minecraft.velocity;

import com.velocitypowered.api.plugin.PluginManager;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.selfupdate.ProxyUpdateSite;
import gg.modl.minecraft.core.selfupdate.SelfUpdateException;

import java.nio.file.Path;

final class VelocityUpdateSite extends ProxyUpdateSite {
    private final PluginManager plugins;

    VelocityUpdateSite(PluginManager plugins) {
        super(PlatformType.VELOCITY);
        this.plugins = plugins;
    }

    @Override
    public Path runningJar() throws SelfUpdateException {
        return plugins.getPlugin(PluginInfo.ID).flatMap(modl -> modl.getDescription().getSource())
                .orElseThrow(SelfUpdateException::withoutJar);
    }
}
