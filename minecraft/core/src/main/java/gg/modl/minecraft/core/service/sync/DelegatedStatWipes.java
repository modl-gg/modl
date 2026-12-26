package gg.modl.minecraft.core.service.sync;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

final class DelegatedStatWipes {
    static final long REFUSAL_WINDOW_MILLIS = 30_000L;
    static final int REMEMBERED_WIPES = 1024;

    private final LongSupplier clock;
    private final Map<String, HandOver> handOvers = new LinkedHashMap<String, HandOver>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, HandOver> eldest) {
            return size() > REMEMBERED_WIPES;
        }
    };

    DelegatedStatWipes(LongSupplier clock) {
        this.clock = clock;
    }

    synchronized void handedOver(String punishmentId) {
        handOvers.computeIfAbsent(punishmentId, ignored -> new HandOver(clock.getAsLong()));
    }

    synchronized boolean overdue(String punishmentId) {
        HandOver handOver = handOvers.get(punishmentId);
        return handOver != null && clock.getAsLong() - handOver.firstAt >= REFUSAL_WINDOW_MILLIS;
    }

    synchronized boolean reportOverdue(String punishmentId) {
        HandOver handOver = handOvers.get(punishmentId);
        if (handOver == null || handOver.reported || !overdue(punishmentId)) return false;
        handOver.reported = true;
        return true;
    }

    synchronized void forget(String punishmentId) {
        handOvers.remove(punishmentId);
    }

    private static final class HandOver {
        private final long firstAt;
        private boolean reported;

        private HandOver(long firstAt) {
            this.firstAt = firstAt;
        }
    }
}
