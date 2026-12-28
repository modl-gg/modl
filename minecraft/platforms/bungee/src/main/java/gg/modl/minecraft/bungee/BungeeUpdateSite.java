package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.selfupdate.ProxyUpdateSite;
import gg.modl.minecraft.core.selfupdate.SelfUpdateException;
import net.md_5.bungee.api.plugin.Plugin;

import java.io.File;
import java.nio.file.Path;

final class BungeeUpdateSite extends ProxyUpdateSite {
    private final Plugin plugin;

    BungeeUpdateSite(Plugin plugin) {
        super(PlatformType.BUNGEECORD);
        this.plugin = plugin;
    }

    @Override
    public Path runningJar() throws SelfUpdateException {
        File file = plugin.getDescription().getFile();
        if (file == null) throw SelfUpdateException.withoutJar();
        return file.toPath();
    }
}
