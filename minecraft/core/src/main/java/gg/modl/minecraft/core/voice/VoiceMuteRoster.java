package gg.modl.minecraft.core.voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public final class VoiceMuteRoster {
    public static final long PERMANENT = Long.MAX_VALUE;

    private final ConcurrentMap<UUID, Long> mutedUntil = new ConcurrentHashMap<>();
    private final List<VoiceMuteRosterListener> listeners = new CopyOnWriteArrayList<>();
    private final Object writes = new Object();
    private final Consumer<RuntimeException> failures;
    private volatile long revision;

    public VoiceMuteRoster(Consumer<RuntimeException> failures) {
        this.failures = failures;
    }

    public boolean isMuted(UUID player, long nowMillis) {
        Long until = mutedUntil.get(player);
        return until != null && until > nowMillis;
    }

    public long mutedUntil(UUID player) {
        Long until = mutedUntil.get(player);
        return until == null ? 0L : until;
    }

    public long revision() {
        return revision;
    }

    public Map<UUID, Long> snapshot() {
        return Collections.unmodifiableMap(new HashMap<>(mutedUntil));
    }

    public void mute(UUID player, long untilMillis) {
        boolean newlyMuted;
        synchronized (writes) {
            Long previous = mutedUntil.put(player, untilMillis);
            if (previous != null && previous == untilMillis) return;
            revision++;
            newlyMuted = previous == null;
        }
        if (newlyMuted) notifyListeners(player, true);
    }

    public void unmute(UUID player) {
        synchronized (writes) {
            if (mutedUntil.remove(player) == null) return;
            revision++;
        }
        notifyListeners(player, false);
    }

    public void expire(long nowMillis) {
        List<UUID> ended = new ArrayList<>();
        synchronized (writes) {
            for (Map.Entry<UUID, Long> muted : mutedUntil.entrySet()) {
                if (muted.getValue() <= nowMillis) ended.add(muted.getKey());
            }
            if (ended.isEmpty()) return;
            mutedUntil.keySet().removeAll(ended);
            revision++;
        }
        for (UUID player : ended) notifyListeners(player, false);
    }

    public void replaceAll(Map<UUID, Long> next) {
        Map<UUID, Boolean> changes = new HashMap<>();
        synchronized (writes) {
            for (UUID player : mutedUntil.keySet()) {
                if (!next.containsKey(player)) changes.put(player, false);
            }
            for (Map.Entry<UUID, Long> entry : next.entrySet()) {
                if (!mutedUntil.containsKey(entry.getKey())) changes.put(entry.getKey(), true);
            }
            if (changes.isEmpty() && mutedUntil.equals(next)) return;
            mutedUntil.keySet().retainAll(next.keySet());
            mutedUntil.putAll(next);
            revision++;
        }
        for (Map.Entry<UUID, Boolean> change : changes.entrySet()) notifyListeners(change.getKey(), change.getValue());
    }

    public Runnable listen(VoiceMuteRosterListener listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    private void notifyListeners(UUID player, boolean muted) {
        for (VoiceMuteRosterListener listener : listeners) notifySafely(listener, player, muted);
    }

    private void notifySafely(VoiceMuteRosterListener listener, UUID player, boolean muted) {
        try {
            listener.rosterChanged(player, muted);
        } catch (RuntimeException failure) {
            failures.accept(failure);
        }
    }
}
