package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.AudienceSampleClock;
import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import lombok.Value;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

final class PlasmoAudienceSampler {
    static final long ACTIVE_MILLIS = 500L;

    private final LongSupplier clock;
    private final Map<UUID, ActiveSources> speakers = new ConcurrentHashMap<>();

    PlasmoAudienceSampler(LongSupplier clock) {
        this.clock = clock;
    }

    Optional<Audience> sample(UUID speaker, SourceUse use, Supplier<Set<UUID>> listeners) {
        return speakers.computeIfAbsent(speaker, first -> new ActiveSources()).sample(use, clock.getAsLong(), listeners);
    }

    void forget(UUID speaker) {
        speakers.remove(speaker);
    }

    @Value
    static class SourceUse {
        UUID source;
        short distance;
        long groupHash;
    }

    @Value
    static class Audience {
        Set<UUID> listeners;
        long groupHash;
    }

    private static final class ActiveSources {
        private final Map<UUID, SourceSample> samples = new LinkedHashMap<>();

        private synchronized Optional<Audience> sample(SourceUse use, long now, Supplier<Set<UUID>> listeners) {
            boolean changed = samples.values().removeIf(sample -> now - sample.lastPacketAt > ACTIVE_MILLIS);
            SourceSample current = samples.get(use.getSource());
            if (current == null || !current.use.equals(use) || now - current.sampledAt >= AudienceSampleClock.INTERVAL_MILLIS) {
                current = new SourceSample(use, now, listeners.get());
                samples.put(use.getSource(), current);
                changed = true;
            }
            current.lastPacketAt = now;
            return changed ? Optional.of(union()) : Optional.empty();
        }

        private Audience union() {
            Set<UUID> listeners = new LinkedHashSet<>();
            long groupHash = VoiceEvidenceTap.NO_GROUP;
            for (SourceSample sample : samples.values()) {
                listeners.addAll(sample.listeners);
                if (groupHash == VoiceEvidenceTap.NO_GROUP) groupHash = sample.use.getGroupHash();
            }
            return new Audience(Collections.unmodifiableSet(listeners), groupHash);
        }
    }

    private static final class SourceSample {
        private final SourceUse use;
        private final long sampledAt;
        private final Set<UUID> listeners;
        private long lastPacketAt;

        private SourceSample(SourceUse use, long sampledAt, Set<UUID> listeners) {
            this.use = use;
            this.sampledAt = sampledAt;
            this.listeners = listeners;
        }
    }
}
