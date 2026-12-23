package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.proxy.ProxyServer;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.ProxyVoice;
import gg.modl.minecraft.voice.plasmo.proxy.PlasmoProxyIntegration;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class VelocityVoice {
    static final String PLASMO_VOICE = "plasmovoice";

    private VelocityVoice() {
    }

    static Optional<ProxyVoice> create(ProxyServer server, PluginLoader loader, VelocityPlatform platform,
                                       PluginLogger logger) {
        if (installedVersion(server) == null) return Optional.empty();
        return Optional.of(ProxyVoice.create(new PlasmoProxyIntegration(() -> installedVersion(server)), loader.getVoiceMuteRoster(),
                platform, (player, node) -> server.getPlayer(player).map(online -> online.hasPermission(node)).orElse(false),
                loader::getLocaleManager, loader.getPanelUrl()::known, logger));
    }

    private static @Nullable String installedVersion(ProxyServer server) {
        Optional<PluginContainer> plugin = server.getPluginManager().getPlugin(PLASMO_VOICE);
        return plugin.flatMap(container -> container.getDescription().getVersion()).orElse(null);
    }

    public static final class Players {
        private final ProxyVoice voice;

        Players(ProxyVoice voice) {
            this.voice = voice;
        }

        @Subscribe
        public void onPostLogin(PostLoginEvent event) {
            voice.playerJoined(event.getPlayer().getUniqueId());
        }

        @Subscribe
        public void onDisconnect(DisconnectEvent event) {
            voice.playerLeft(event.getPlayer().getUniqueId());
        }
    }
}
