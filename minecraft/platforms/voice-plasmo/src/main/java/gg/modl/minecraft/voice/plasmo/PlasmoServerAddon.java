package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceHost;
import org.jspecify.annotations.Nullable;
import su.plo.voice.api.addon.AddonInitializer;
import su.plo.voice.api.addon.AddonLoaderScope;
import su.plo.voice.api.addon.InjectPlasmoVoice;
import su.plo.voice.api.addon.annotation.Addon;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.player.VoiceServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.function.LongSupplier;

@Addon(id = PlasmoServerAddon.ID, name = "modl", scope = AddonLoaderScope.SERVER, version = "3", authors = {"modl"})
public final class PlasmoServerAddon implements AddonInitializer {
    public static final String ID = "pv-addon-modl";

    @InjectPlasmoVoice
    private @Nullable PlasmoVoiceServer voiceServer;

    private final VoiceHost host;
    private final LongSupplier clock;
    private volatile @Nullable Runnable stopListening;

    PlasmoServerAddon(VoiceHost host, LongSupplier clock) {
        this.host = host;
        this.clock = clock;
    }

    @Override
    public void onAddonInitialize() {
        PlasmoVoiceServer server = voiceServer;
        if (server == null) return;
        PlasmoAudienceSampler audience = new PlasmoAudienceSampler(() -> onlineVoicePlayers(server), clock);
        PlasmoMuteListener listener = new PlasmoMuteListener(host, clock, audience);
        server.getEventBus().register(this, listener);
        listener.adoptSessions(onlineVoicePlayers(server));
        stopListening = host.roster().listen((player, muted) -> host.players().runForPlayer(player, () -> refresh(server, player)));
    }

    @Override
    public void onAddonShutdown() {
        Runnable stop = stopListening;
        stopListening = null;
        if (stop != null) stop.run();
        PlasmoVoiceServer server = voiceServer;
        if (server != null) server.getEventBus().unregister(this);
    }

    boolean initialized() {
        return stopListening != null;
    }

    private static Collection<VoiceServerPlayer> onlineVoicePlayers(PlasmoVoiceServer server) {
        Collection<VoiceServerPlayer> players = server.getPlayerManager().getPlayers();
        return players == null ? Collections.<VoiceServerPlayer>emptyList() : new ArrayList<>(players);
    }

    private static void refresh(PlasmoVoiceServer server, UUID player) {
        server.getPlayerManager().getPlayerById(player).ifPresent(online -> server.getTcpPacketManager().broadcastPlayerInfoUpdate(online));
    }
}
