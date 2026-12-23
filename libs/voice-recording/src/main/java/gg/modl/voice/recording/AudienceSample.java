package gg.modl.voice.recording;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class AudienceSample {
    private final long atMs;
    private final Set<UUID> listeners;
    private final long groupHash;

    AudienceSample(long atMs, UUID[] listeners, int count, long groupHash) {
        this.atMs = atMs;
        this.listeners = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(listeners).subList(0, count)));
        this.groupHash = groupHash;
    }

    long atMs() {
        return atMs;
    }

    Set<UUID> listeners() {
        return listeners;
    }

    boolean heardBy(UUID listener) {
        return listeners.contains(listener);
    }

    long groupHash() {
        return groupHash;
    }

    boolean grouped() {
        return groupHash != VoiceRecorder.NO_GROUP;
    }
}
