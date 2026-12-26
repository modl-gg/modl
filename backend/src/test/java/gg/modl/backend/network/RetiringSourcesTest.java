package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RetiringSourcesTest {
    private static final CoreIdentity PROXY = new CoreIdentity("key-1", "proxy");
    private static final CoreIdentity OTHER_PROXY = new CoreIdentity("key-2", "proxy");

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T12:00:00Z"));
    private final RetiringSources<String> sources = new RetiringSources<>(clock);

    @Test
    void aCoreKeepsItsSourceAndAnotherCoreUnderTheSameInstanceGetsAFreshOne() {
        assertThat(sources.claim("instance", PROXY, "connection-1", () -> "first")).isEqualTo("first");
        assertThat(sources.claim("instance", PROXY, "connection-2", () -> "second")).isEqualTo("first");

        assertThat(sources.claim("instance", OTHER_PROXY, "connection-3", () -> "third")).isEqualTo("third");

        assertThat(sources.all()).containsExactly("third");
        assertThat(sources.find("instance")).contains("third");
    }

    @Test
    void aSourceIsDueOnceItsCoreStayedAwayLongEnough() {
        sources.claim("gone", PROXY, "connection-1", () -> "gone");
        sources.claim("connected", OTHER_PROXY, "connection-2", () -> "connected");
        sources.closed("connection-1");

        clock.advance(NetworkLimits.RETIRE_AFTER.minus(Duration.ofSeconds(1)));
        assertThat(sources.due()).isEmpty();
        clock.advance(Duration.ofSeconds(1));

        assertThat(sources.due()).containsExactly("gone");
        assertThat(sources.all()).containsExactly("connected");
        assertThat(sources.due()).isEmpty();
    }

    @Test
    void aReturningCoreKeepsItsSource() {
        sources.claim("instance", PROXY, "connection-1", () -> "kept");
        sources.closed("connection-1");

        assertThat(sources.joined("instance", PROXY, "connection-2")).isEmpty();
        clock.advance(NetworkLimits.RETIRE_AFTER.multipliedBy(2));

        assertThat(sources.due()).isEmpty();
        assertThat(sources.all()).containsExactly("kept");
    }

    @Test
    void theLateCloseOfAnOlderConnectionDoesNotRetireTheSourceOfTheNewOne() {
        sources.claim("instance", PROXY, "connection-1", () -> "kept");
        sources.joined("instance", PROXY, "connection-2");

        sources.closed("connection-1");
        clock.advance(NetworkLimits.RETIRE_AFTER.multipliedBy(2));

        assertThat(sources.due()).isEmpty();
    }

    @Test
    void aCoreThatRestartedUnderANewInstanceRetiresOnlyItsOwnClosedSources() {
        sources.claim("before", PROXY, "connection-1", () -> "before");
        sources.claim("twin", PROXY, "connection-2", () -> "twin");
        sources.claim("other", OTHER_PROXY, "connection-3", () -> "other");
        sources.closed("connection-1");
        sources.closed("connection-3");

        assertThat(sources.joined("after", PROXY, "connection-4")).containsExactly("before");
        assertThat(sources.all()).containsExactly("twin", "other");
        assertThat(sources.isEmpty()).isFalse();
    }
}
