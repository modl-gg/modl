package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class CapabilityLaneTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    @Test
    void aRateLimitAboveTheFloorLowersTheLanesConcurrencyWithoutPausingIt() {
        CapabilityLane lane = new CapabilityLane();
        try (CapabilityLane.Pass pass = lane.admit(4, NOW).admitted().orElseThrow()) {
            assertThat(pass.failed(AiFailureKind.RATE_LIMITED, NOW)).isFalse();
        }

        assertThat(lane.view(4, NOW).pausedUntil()).isNull();
        assertThat(lane.view(4, NOW).concurrencyLimit()).isEqualTo(2);
        assertThat(lane.admit(4, NOW).admitted()).isPresent();
    }

    @Test
    void repeatedRateLimitsAtTheFloorPauseTheLane() {
        CapabilityLane lane = new CapabilityLane();
        boolean paused = false;
        for (int attempt = 0; attempt < 5; attempt++) {
            try (CapabilityLane.Pass pass = lane.admit(1, NOW).admitted().orElseThrow()) {
                paused = pass.failed(AiFailureKind.RATE_LIMITED, NOW);
            }
        }

        assertThat(paused).isTrue();
        assertThat(lane.view(1, NOW).pausedUntil()).isNotNull();
        assertThat(lane.admit(1, NOW).paused()).isTrue();
    }

    @Test
    void aRateLimitOnTheProbeReopensThePause() {
        CapabilityLane lane = new CapabilityLane();
        try (CapabilityLane.Pass pass = lane.admit(4, NOW).admitted().orElseThrow()) {
            pass.failed(AiFailureKind.AUTH, NOW);
        }
        Instant later = NOW.plus(Duration.ofHours(1));

        try (CapabilityLane.Pass probe = lane.admit(4, later).admitted().orElseThrow()) {
            assertThat(probe.failed(AiFailureKind.RATE_LIMITED, later)).isTrue();
        }

        assertThat(lane.view(4, later).pausedUntil()).isNotNull();
    }

    @Test
    void successesRestoreTheConfiguredConcurrency() {
        CapabilityLane lane = new CapabilityLane();
        try (CapabilityLane.Pass pass = lane.admit(4, NOW).admitted().orElseThrow()) {
            pass.failed(AiFailureKind.RATE_LIMITED, NOW);
        }
        assertThat(lane.view(4, NOW).concurrencyLimit()).isEqualTo(2);

        for (int attempt = 0; attempt < 2; attempt++) {
            try (CapabilityLane.Pass pass = lane.admit(4, NOW).admitted().orElseThrow()) {
                pass.succeeded(NOW);
            }
        }

        assertThat(lane.view(4, NOW).concurrencyLimit()).isEqualTo(4);
    }

    @Test
    void aResetRestoresTheConfiguredConcurrencyAtOnce() {
        CapabilityLane lane = new CapabilityLane();
        for (int attempt = 0; attempt < 2; attempt++) {
            try (CapabilityLane.Pass pass = lane.admit(4, NOW).admitted().orElseThrow()) {
                pass.failed(AiFailureKind.RATE_LIMITED, NOW);
            }
        }
        assertThat(lane.view(4, NOW).concurrencyLimit()).isEqualTo(1);

        lane.reset();

        assertThat(lane.view(4, NOW).concurrencyLimit()).isEqualTo(4);
        assertThat(lane.view(4, NOW).lastFailure()).isNull();
    }

    @Test
    void aFullLaneRefusesWithoutPausing() {
        CapabilityLane lane = new CapabilityLane();
        CapabilityLane.Pass held = lane.admit(1, NOW).admitted().orElseThrow();

        CapabilityLane.Admission refused = lane.admit(1, NOW);

        assertThat(refused.admitted()).isEmpty();
        assertThat(refused.refusal()).isEqualTo(AiFailureKind.BUSY);
        assertThat(refused.paused()).isFalse();
        held.close();
        assertThat(lane.admit(1, NOW).admitted()).isPresent();
    }

    @Test
    void anAuthenticationFailurePausesTheLane() {
        CapabilityLane lane = new CapabilityLane();
        try (CapabilityLane.Pass pass = lane.admit(2, NOW).admitted().orElseThrow()) {
            pass.failed(AiFailureKind.AUTH, NOW);
        }

        assertThat(lane.view(2, NOW).pausedUntil()).isNotNull();
        assertThat(lane.admit(2, NOW).paused()).isTrue();
    }

    @Test
    void aCallQueuedBehindAFailingOneIsRefusedOnceTheLaneIsPaused() throws Exception {
        CapabilityLane lane = new CapabilityLane();
        CapabilityLane.Pass running = lane.admit(1, NOW).admitted().orElseThrow();
        CompletableFuture<CapabilityLane.Admission> queued =
            CompletableFuture.supplyAsync(() -> lane.admit(1, Duration.ofSeconds(30), () -> NOW));
        awaitQueued(lane);

        running.failed(AiFailureKind.AUTH, NOW);
        running.close();

        CapabilityLane.Admission refused = queued.get(10, TimeUnit.SECONDS);
        assertThat(refused.admitted()).isEmpty();
        assertThat(refused.paused()).isTrue();
        assertThat(lane.admit(1, NOW.plus(Duration.ofHours(1))).admitted()).isPresent();
    }

    @Test
    void lanesAreIndependent() {
        CapabilityLane report = new CapabilityLane();
        CapabilityLane live = new CapabilityLane();
        try (CapabilityLane.Pass pass = live.admit(2, NOW).admitted().orElseThrow()) {
            pass.failed(AiFailureKind.AUTH, NOW);
        }

        assertThat(report.admit(2, NOW).admitted()).isPresent();
    }

    private static void awaitQueued(CapabilityLane lane) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (lane.waiting() != 1) {
            assertThat(System.nanoTime()).as("a queued caller").isLessThan(deadline);
            Thread.sleep(10);
        }
    }
}
