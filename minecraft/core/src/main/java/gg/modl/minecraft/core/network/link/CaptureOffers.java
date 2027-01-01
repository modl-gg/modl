package gg.modl.minecraft.core.network.link;

import lombok.Value;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

final class CaptureOffers {
    static final long KEEP_MS = 5_000;
    static final int MAX_TARGETS = 1_024;

    private final LongSupplier clock;
    private final Map<Target, Offer> offersOldestFirst = new LinkedHashMap<>();

    CaptureOffers(LongSupplier clock) {
        this.clock = clock;
    }

    synchronized CompletableFuture<Boolean> offer(UUID player, String server, Supplier<CompletableFuture<Boolean>> ask) {
        long now = clock.getAsLong();
        forgetExpired(now);
        Target target = new Target(player, server);
        Offer known = offersOldestFirst.get(target);
        if (known != null) return known.answer.thenApply(offered -> offered);
        if (offersOldestFirst.size() >= MAX_TARGETS) removeOldest();
        CompletableFuture<Boolean> answer = ask.get();
        offersOldestFirst.put(target, new Offer(answer, now));
        return answer.thenApply(offered -> offered);
    }

    synchronized void clear() {
        offersOldestFirst.clear();
    }

    private void forgetExpired(long now) {
        Iterator<Offer> oldest = offersOldestFirst.values().iterator();
        while (oldest.hasNext() && now - oldest.next().askedAt >= KEEP_MS) oldest.remove();
    }

    private void removeOldest() {
        Iterator<Target> oldest = offersOldestFirst.keySet().iterator();
        oldest.next();
        oldest.remove();
    }

    @Value
    private static class Target {
        UUID player;
        String server;
    }

    private static final class Offer {
        private final CompletableFuture<Boolean> answer;
        private final long askedAt;

        private Offer(CompletableFuture<Boolean> answer, long askedAt) {
            this.answer = answer;
            this.askedAt = askedAt;
        }
    }
}
