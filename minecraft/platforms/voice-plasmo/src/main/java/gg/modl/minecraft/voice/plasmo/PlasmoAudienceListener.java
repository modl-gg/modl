package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.voice.plasmo.PlasmoAudienceSampler.SourceUse;
import org.jspecify.annotations.Nullable;
import su.plo.slib.api.server.position.ServerPos3d;
import su.plo.voice.api.event.EventPriority;
import su.plo.voice.api.event.EventSubscribe;
import su.plo.voice.api.server.audio.capture.PlayerActivationInfo;
import su.plo.voice.api.server.audio.source.ServerAudioSource;
import su.plo.voice.api.server.audio.source.ServerBroadcastSource;
import su.plo.voice.api.server.audio.source.ServerDirectSource;
import su.plo.voice.api.server.audio.source.ServerProximitySource;
import su.plo.voice.api.server.event.audio.source.ServerSourceAudioPacketEvent;
import su.plo.voice.api.server.event.connection.UdpClientDisconnectedEvent;
import su.plo.voice.api.server.player.VoicePlayer;
import su.plo.voice.api.server.player.VoiceServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class PlasmoAudienceListener {
    private final VoiceHost host;
    private final Supplier<Collection<VoiceServerPlayer>> online;
    private final PlasmoAudienceSampler sampler;

    PlasmoAudienceListener(VoiceHost host, LongSupplier clock, Supplier<Collection<VoiceServerPlayer>> online) {
        this.host = host;
        this.online = online;
        this.sampler = new PlasmoAudienceSampler(clock);
    }

    @EventSubscribe(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSourceAudio(ServerSourceAudioPacketEvent event) {
        PlayerActivationInfo activation = event.getActivationInfo();
        if (activation == null) return;
        UUID speaker = PlasmoMuteListener.uuidOf(activation.getPlayer());
        VoiceEvidenceTap evidence = host.evidence();
        if (!evidence.wantsAudience(speaker)) return;
        ServerAudioSource<?> source = event.getSource();
        short distance = event.getDistance();
        long groupHash = source instanceof ServerProximitySource ? VoiceEvidenceTap.NO_GROUP
                : VoiceEvidenceTap.groupHash(activation.getAudioPacket().getActivationId());
        sampler.sample(speaker, new SourceUse(source.getId(), distance, groupHash), () -> listeners(source, distance, speaker))
                .ifPresent(audience -> evidence.onAudience(speaker, audience.getListeners(), audience.getGroupHash()));
    }

    @EventSubscribe
    public void onDisconnected(UdpClientDisconnectedEvent event) {
        sampler.forget(PlasmoMuteListener.uuidOf(event.getConnection().getPlayer()));
    }

    private Set<UUID> listeners(ServerAudioSource<?> source, short distance, UUID speaker) {
        Set<UUID> listeners = new LinkedHashSet<>();
        for (VoicePlayer candidate : reached(source, distance)) {
            if (candidate.hasVoiceChat() && !candidate.isVoiceDisabled() && source.matchFilters(candidate)) {
                listeners.add(PlasmoMuteListener.uuidOf(candidate));
            }
        }
        listeners.remove(speaker);
        return listeners;
    }

    private Collection<? extends VoicePlayer> reached(ServerAudioSource<?> source, short distance) {
        if (source instanceof ServerProximitySource) return inRange(((ServerProximitySource<?>) source).getPosition(), distance);
        if (source instanceof ServerBroadcastSource) return namedOrEveryone(((ServerBroadcastSource) source).getPlayers());
        if (source instanceof ServerDirectSource) return onlyIfPresent(((ServerDirectSource) source).getPlayer());
        return Collections.emptyList();
    }

    private Collection<? extends VoicePlayer> namedOrEveryone(@Nullable Collection<? extends VoicePlayer> named) {
        return named == null ? online.get() : named;
    }

    private static Collection<VoicePlayer> onlyIfPresent(@Nullable VoicePlayer player) {
        return player == null ? Collections.emptyList() : Collections.singletonList(player);
    }

    private Collection<VoiceServerPlayer> inRange(ServerPos3d origin, short distance) {
        String world = origin.getWorld().getKey();
        double range = (double) distance * distance;
        List<VoiceServerPlayer> inRange = new ArrayList<>();
        for (VoiceServerPlayer candidate : online.get()) {
            ServerPos3d position = candidate.getInstance().getServerPosition();
            if (world.equals(position.getWorld().getKey()) && origin.distanceSquared(position) <= range) inRange.add(candidate);
        }
        return inRange;
    }
}
