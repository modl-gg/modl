package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.voice.format.VoicePacketFlags;
import su.plo.voice.api.event.EventPriority;
import su.plo.voice.api.event.EventSubscribe;
import su.plo.voice.api.server.event.audio.source.PlayerSpeakEvent;
import su.plo.voice.api.server.event.connection.UdpClientConnectedEvent;
import su.plo.voice.api.server.event.connection.UdpClientDisconnectedEvent;
import su.plo.voice.api.server.event.player.PlayerInfoCreateEvent;
import su.plo.voice.api.server.player.VoicePlayer;

import java.util.Collection;
import java.util.UUID;
import java.util.function.LongSupplier;

public final class PlasmoMuteListener {
    private final VoiceHost host;
    private final LongSupplier clock;

    public PlasmoMuteListener(VoiceHost host, LongSupplier clock) {
        this.host = host;
        this.clock = clock;
    }

    @EventSubscribe(priority = EventPriority.LOWEST)
    public void onSpeak(PlayerSpeakEvent event) {
        UUID speaker = uuidOf(event.getPlayer());
        if (host.roster().isMuted(speaker, clock.getAsLong())) {
            event.setCancelled(true);
            host.mutedSpeakers().speakingWhileMuted(speaker);
            return;
        }
        host.evidence().onPacket(speaker, event.getPacket().getData(), packetFlags(event.getPacket().isStereo()));
    }

    @EventSubscribe(priority = EventPriority.HIGHEST)
    public void onPlayerInfo(PlayerInfoCreateEvent event) {
        if (host.roster().isMuted(uuidOf(event.getPlayer()), clock.getAsLong())) event.getVoicePlayerInfo().setMuted(true);
    }

    public void adoptSessions(Collection<? extends VoicePlayer> players) {
        for (VoicePlayer player : players) {
            if (player.hasVoiceChat() && !player.isVoiceDisabled()) host.sessions().connected(uuidOf(player));
        }
    }

    @EventSubscribe
    public void onConnected(UdpClientConnectedEvent event) {
        host.sessions().connected(uuidOf(event.getConnection().getPlayer()));
    }

    @EventSubscribe
    public void onDisconnected(UdpClientDisconnectedEvent event) {
        host.sessions().disconnected(uuidOf(event.getConnection().getPlayer()));
    }

    static int packetFlags(boolean stereo) {
        return VoicePacketFlags.ENCRYPTED | (stereo ? VoicePacketFlags.STEREO : VoicePacketFlags.NONE);
    }

    static UUID uuidOf(VoicePlayer player) {
        return player.getInstance().getUuid();
    }
}
