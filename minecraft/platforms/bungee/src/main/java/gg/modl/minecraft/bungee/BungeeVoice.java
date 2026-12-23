package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.ProxyVoice;
import gg.modl.minecraft.voice.plasmo.proxy.PlasmoProxyIntegration;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class BungeeVoice {
    static final String PLASMO_VOICE = "PlasmoVoice";

    private BungeeVoice() {
    }

    static Optional<ProxyVoice> create(Plugin plugin, PluginLoader loader, BungeePlatform platform, PluginLogger logger) {
        if (installedVersion(plugin) == null) return Optional.empty();
        return Optional.of(ProxyVoice.create(new PlasmoProxyIntegration(() -> installedVersion(plugin)), loader.getVoiceMuteRoster(),
                platform, (player, node) -> {
                    ProxiedPlayer online = plugin.getProxy().getPlayer(player);
                    return online != null && online.hasPermission(node);
                }, loader::getLocaleManager, loader.getPanelUrl()::known, logger));
    }

    private static @Nullable String installedVersion(Plugin plugin) {
        Plugin voice = plugin.getProxy().getPluginManager().getPlugin(PLASMO_VOICE);
        return voice == null ? null : voice.getDescription().getVersion();
    }

    public static final class Players implements Listener {
        private final ProxyVoice voice;

        Players(ProxyVoice voice) {
            this.voice = voice;
        }

        @EventHandler
        public void onPostLogin(PostLoginEvent event) {
            voice.playerJoined(event.getPlayer().getUniqueId());
        }

        @EventHandler
        public void onDisconnect(PlayerDisconnectEvent event) {
            voice.playerLeft(event.getPlayer().getUniqueId());
        }
    }
}
