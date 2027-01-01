package gg.modl.minecraft.core.network.link;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaptureOffersTest {
    private final AtomicLong now = new AtomicLong();
    private final AtomicInteger asked = new AtomicInteger();
    private final CaptureOffers offers = new CaptureOffers(now::get);

    @Test
    void theOldestTargetMakesRoomWhenTooManyAreRemembered() {
        UUID first = UUID.randomUUID();
        offer(first);
        UUID last = first;
        for (int target = 0; target < CaptureOffers.MAX_TARGETS; target++) {
            last = UUID.randomUUID();
            offer(last);
        }
        int before = asked.get();

        offer(last);
        assertEquals(before, asked.get());
        offer(first);
        assertEquals(before + 1, asked.get());
    }

    @Test
    void anAnswerIsForgottenAfterAFewSeconds() {
        UUID target = UUID.randomUUID();
        offer(target);
        now.set(CaptureOffers.KEEP_MS - 1);
        offer(target);
        assertEquals(1, asked.get());

        now.set(CaptureOffers.KEEP_MS);
        offer(target);
        assertEquals(2, asked.get());
    }

    private void offer(UUID target) {
        assertTrue(offers.offer(target, "lobby", () -> {
            asked.incrementAndGet();
            return CompletableFuture.completedFuture(true);
        }).join());
    }
}
