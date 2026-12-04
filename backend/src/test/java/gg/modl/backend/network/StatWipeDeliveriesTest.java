package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatWipeDeliveriesTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final StatWipeDeliveries deliveries = new StatWipeDeliveries(clock);

    @Test
    void aWipeThatReachedNoMemberIsSettledByTheServerThatRanIt() {
        assertThat(deliveries.settledBy("p1", "paper")).isTrue();

        deliveries.delivered("p2", List.of());

        assertThat(deliveries.settledBy("p2", null)).isTrue();
    }

    @Test
    void aWipeStaysOpenUntilEveryMemberItReachedAcknowledgedIt() {
        deliveries.delivered("p1", List.of("lobby", "survival"));

        assertThat(deliveries.settledBy("p1", "survival")).isFalse();
        assertThat(deliveries.settledBy("p1", "survival")).isFalse();
        assertThat(deliveries.settledBy("p1", "hub")).isFalse();
        assertThat(deliveries.settledBy("p1", "LOBBY")).isTrue();
    }

    @Test
    void aNewDeliveryWaitsForEveryMemberItReachesAgain() {
        deliveries.delivered("p1", List.of("lobby", "survival"));
        assertThat(deliveries.settledBy("p1", "survival")).isFalse();

        deliveries.delivered("p1", List.of("lobby", "survival"));

        assertThat(deliveries.settledBy("p1", "lobby")).isFalse();
        assertThat(deliveries.settledBy("p1", "survival")).isTrue();
    }

    @Test
    void aDeliveryNobodyFinishesIsForgottenAfterItsRetention() {
        deliveries.delivered("p1", List.of("lobby", "survival"));
        assertThat(deliveries.settledBy("p1", "survival")).isFalse();

        clock.advance(NetworkLimits.STAT_WIPE_DELIVERY_RETAINED.plus(Duration.ofSeconds(1)));

        assertThat(deliveries.settledBy("p1", "survival")).isTrue();
    }

    @Test
    void theOldestDeliveriesAreForgottenAboveTheLimit() {
        for (int index = 0; index <= NetworkLimits.TRACKED_STAT_WIPE_DELIVERIES; index++) {
            deliveries.delivered("p" + index, List.of("lobby", "survival"));
        }

        assertThat(deliveries.settledBy("p0", "lobby")).isTrue();
        assertThat(deliveries.settledBy("p1", "lobby")).isFalse();
    }
}
