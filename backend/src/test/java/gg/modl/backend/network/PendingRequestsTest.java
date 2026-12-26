package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class PendingRequestsTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final int PER_OWNER = 2;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T12:00:00Z"));
    private final PendingRequests<String> pending = new PendingRequests<>(clock, TIMEOUT, PER_OWNER);

    @Test
    void onlyTheResponderCompletesARequestAndOnlyOnce() {
        assertThat(pending.track("r1", "owner", "responder", "value")).isTrue();

        assertThat(pending.complete("r1", "someone-else")).isEmpty();
        assertThat(pending.get("r1")).map(PendingRequests.Entry::value).contains("value");
        assertThat(pending.complete("r1", "responder")).map(PendingRequests.Entry::owner).contains("owner");
        assertThat(pending.complete("r1", "responder")).isEmpty();
        assertThat(pending.get("r1")).isEmpty();
    }

    @Test
    void aRequestIdInUseIsRefusedAndKeepsItsFirstRequest() {
        pending.track("r1", "owner", "responder", "first");

        assertThat(pending.track("r1", "other-owner", "responder", "second")).isFalse();
        assertThat(pending.complete("r1", "responder")).map(PendingRequests.Entry::value).contains("first");
    }

    @Test
    void anOwnerIsBoundedAndEveryWayOutFreesItsSlot() {
        fill("owner");
        assertThat(pending.track("other", "other-owner", "other-responder", "value")).isTrue();
        assertThat(pending.track("more", "owner", "responder", "value")).isFalse();

        pending.complete("owner-0", "responder");
        assertThat(pending.track("owner-0", "owner", "responder", "value")).isTrue();
        assertThat(pending.track("more", "owner", "responder", "value")).isFalse();

        assertThat(pending.responderClosed("responder")).hasSize(PER_OWNER);
        fill("owner");

        clock.advance(TIMEOUT);
        assertThat(pending.expire()).hasSize(PER_OWNER + 1);
        fill("owner");

        pending.ownerClosed("owner");
        fill("owner");
    }

    @Test
    void aRequestExpiresAtItsDeadlineAndNotBefore() {
        pending.track("early", "owner", "responder", "value");
        clock.advance(Duration.ofSeconds(1));
        pending.track("late", "owner", "responder", "value");

        clock.advance(TIMEOUT.minus(Duration.ofSeconds(2)));
        assertThat(pending.expire()).isEmpty();
        clock.advance(Duration.ofSeconds(1));

        assertThat(pending.expire()).extracting(PendingRequests.Entry::requestId).containsExactly("early");
        assertThat(pending.get("late")).isPresent();
    }

    @Test
    void aClosedResponderEndsOnlyItsOwnRequestsInTheOrderTheyCame() {
        pending.track("r1", "owner", "responder", "value");
        pending.track("r2", "owner", "other-responder", "value");
        pending.track("r3", "other-owner", "responder", "value");

        assertThat(pending.responderClosed("responder")).extracting(PendingRequests.Entry::requestId).containsExactly("r1", "r3");
        assertThat(pending.get("r2")).isPresent();
    }

    private void fill(String owner) {
        for (int index = 0; index < PER_OWNER; index++) {
            assertThat(pending.track(owner + "-" + index, owner, "responder", "value")).isTrue();
        }
    }
}
