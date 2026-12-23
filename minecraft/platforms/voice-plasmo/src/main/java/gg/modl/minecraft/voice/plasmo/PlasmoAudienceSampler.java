package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.AudienceSampleClock;
import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import su.plo.slib.api.server.entity.player.McServerPlayer;
import su.plo.slib.api.server.position.ServerPos3d;
import su.plo.voice.api.server.player.VoicePlayer;
import su.plo.voice.api.server.player.VoiceServerPlayer;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

final class PlasmoAudienceSampler implements PlasmoMuteListener.AudienceSink {
    private final Supplier<Collection<VoiceServerPlayer>> players;
    private final LongSupplier clock;
    private final AudienceSampleClock sampleClock = new AudienceSampleClock();

    PlasmoAudienceSampler(Supplier<Collection<VoiceServerPlayer>> players, LongSupplier clock) {
        this.players = players;
        this.clock = clock;
    }

    @Override
    public void speaking(VoiceEvidenceTap evidence, VoicePlayer speaker, short distance) {
        if (!(speaker instanceof VoiceServerPlayer)) return;
        UUID speakerId = PlasmoMuteListener.uuidOf(speaker);
        if (!sampleClock.due(speakerId, clock.getAsLong(), false, distance)) return;
        evidence.onAudience(speakerId, listeners((VoiceServerPlayer) speaker, distance, players.get()), VoiceEvidenceTap.NO_GROUP);
    }

    @Override
    public void forget(UUID speaker) {
        sampleClock.forget(speaker);
    }

    static Set<UUID> listeners(VoiceServerPlayer speaker, short distance, Collection<VoiceServerPlayer> candidates) {
        Set<UUID> listeners = new LinkedHashSet<>();
        McServerPlayer source = speaker.getInstance();
        ServerPos3d origin = source.getServerPosition();
        String world = origin.getWorld().getKey();
        double range = (double) distance * distance;
        for (VoiceServerPlayer candidate : candidates) {
            if (listeners.size() >= AudienceSampleClock.MAX_LISTENERS) break;
            McServerPlayer listener = candidate.getInstance();
            if (listener.getUuid().equals(source.getUuid())) continue;
            if (!candidate.hasVoiceChat() || candidate.isVoiceDisabled()) continue;
            ServerPos3d position = listener.getServerPosition();
            if (!world.equals(position.getWorld().getKey())) continue;
            if (origin.distanceSquared(position) <= range) listeners.add(listener.getUuid());
        }
        return listeners;
    }
}
