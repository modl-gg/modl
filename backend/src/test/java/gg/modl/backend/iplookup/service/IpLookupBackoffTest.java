package gg.modl.backend.iplookup.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.iplookup.model.IpLookupAccess;
import gg.modl.backend.iplookup.model.IpLookupProvider;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class IpLookupBackoffTest {
    private static final Instant NOON = Instant.parse("2026-11-22T12:00:00Z");
    private static final IpLookupAccess KEYLESS = IpLookupAccess.keyless(IpLookupProvider.PROXYCHECK_KEYLESS);
    private static final IpLookupAccess IPHUB = IpLookupAccess.keyed(IpLookupProvider.IPHUB, "hub-key");
    private static final IpLookupAccess IPHUB_NEW_KEY = IpLookupAccess.keyed(IpLookupProvider.IPHUB, "new-hub-key");

    private final MutableClock clock = new MutableClock(NOON);
    private final IpLookupBackoff backoff = new IpLookupBackoff(clock);

    @Test
    void theDailyLimitIsAnnouncedEvenWhileAnEarlierFailurePauseIsActive() {
        backoff.pauseAfterFailure(KEYLESS);

        assertThat(backoff.pauseUntilNextDay(KEYLESS)).isTrue();
        assertThat(backoff.pauseUntilNextDay(KEYLESS)).isFalse();
    }

    @Test
    void aRefusalAfterAnExpiredPauseIsAnnouncedAgain() {
        assertThat(backoff.pauseAfterRefusal(IPHUB)).isTrue();
        assertThat(backoff.pauseAfterRefusal(IPHUB)).isFalse();

        clock.advance(IpLookupBackoff.AFTER_REFUSAL.plus(Duration.ofSeconds(1)));

        assertThat(backoff.allows(IPHUB)).isTrue();
        assertThat(backoff.pauseAfterRefusal(IPHUB)).isTrue();
    }

    @Test
    void aRefusalDuringAFailurePauseIsAnnounced() {
        backoff.pauseAfterFailure(IPHUB);

        assertThat(backoff.pauseAfterRefusal(IPHUB)).isTrue();
        assertThat(backoff.allows(IPHUB)).isFalse();
    }

    @Test
    void theNextDayEndsTheDailyPause() {
        backoff.pauseUntilNextDay(KEYLESS);
        clock.advance(Duration.ofHours(12));

        assertThat(backoff.allows(KEYLESS)).isTrue();
        assertThat(backoff.pauseUntilNextDay(KEYLESS)).isTrue();
    }

    @Test
    void aFailureDuringTheDailyLimitKeepsTheDailyPauseAndItsAnnouncement() {
        backoff.pauseUntilNextDay(KEYLESS);

        backoff.pauseAfterFailure(KEYLESS);
        clock.advance(IpLookupBackoff.AFTER_FAILURE.plus(Duration.ofSeconds(1)));

        assertThat(backoff.allows(KEYLESS)).isFalse();
        assertThat(backoff.pauseUntilNextDay(KEYLESS)).isFalse();
    }

    @Test
    void aFailureDuringARefusalKeepsTheRefusalPauseAndItsAnnouncement() {
        backoff.pauseAfterRefusal(IPHUB);

        backoff.pauseAfterFailure(IPHUB);
        clock.advance(IpLookupBackoff.AFTER_FAILURE.plus(Duration.ofSeconds(1)));

        assertThat(backoff.allows(IPHUB)).isFalse();
        assertThat(backoff.pauseAfterRefusal(IPHUB)).isFalse();
        clock.advance(IpLookupBackoff.AFTER_REFUSAL);
        assertThat(backoff.allows(IPHUB)).isTrue();
    }

    @Test
    void aPauseBelongsToTheKeyInUse() {
        backoff.pauseAfterRefusal(IPHUB);

        assertThat(backoff.allows(IPHUB)).isFalse();
        assertThat(backoff.allows(IPHUB_NEW_KEY)).isTrue();
    }

    @Test
    void clearingLiftsEveryKindOfPause() {
        backoff.pauseAfterRefusal(IPHUB);
        backoff.pauseAfterFailure(IPHUB);

        backoff.clear(IPHUB);

        assertThat(backoff.allows(IPHUB)).isTrue();
        assertThat(backoff.pauseAfterRefusal(IPHUB)).isTrue();
    }
}
