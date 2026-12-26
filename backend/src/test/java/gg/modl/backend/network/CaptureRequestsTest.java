package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.capture.CaptureGrant;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CaptureRequestsTest {
    private static final String TARGET = "00000000-0000-0000-0000-000000000001";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T12:00:00Z"));
    private final CaptureRequests captures = new CaptureRequests(clock);

    @Test
    void aMemberClaimsTheVoiceRequestRoutedToItOnce() {
        assertThat(captures.track(core(MediaKind.VOICE, "request-1"))).isTrue();

        Optional<CaptureGrant> grant = captures.claim(MediaKind.VOICE, "request-1", "LOBBY", TARGET.toUpperCase(Locale.ROOT));

        assertThat(grant).map(CaptureGrant::requesterKind).contains(CaptureRequesterKind.CORE);
        assertThat(captures.claim(MediaKind.VOICE, "request-1", "lobby", TARGET)).isEmpty();
    }

    @Test
    void aClaimForAnotherKindServerOrTargetIsRefused() {
        captures.track(core(MediaKind.VOICE, "request-1"));

        assertThat(captures.claim(MediaKind.REPLAY, "request-1", "lobby", TARGET)).isEmpty();
        assertThat(captures.claim(MediaKind.VOICE, "request-1", "survival", TARGET)).isEmpty();
        assertThat(captures.claim(MediaKind.VOICE, "request-1", "lobby", "00000000-0000-0000-0000-000000000002")).isEmpty();
        assertThat(captures.claim(MediaKind.VOICE, "request-1", "lobby", TARGET)).isPresent();
    }

    @Test
    void aRestoredGrantCanBeClaimedAgain() {
        captures.track(core(MediaKind.VOICE, "request-1"));
        CaptureGrant grant = captures.claim(MediaKind.VOICE, "request-1", "lobby", TARGET).orElseThrow();

        captures.restore(grant);

        assertThat(captures.claim(MediaKind.VOICE, "request-1", "lobby", TARGET)).contains(grant);
    }

    @Test
    void aVoiceRequestExpiresAfterItsDeadline() {
        captures.track(core(MediaKind.VOICE, "request-1"));

        clock.advance(NetworkLimits.VOICE_CAPTURE_DEADLINE.minus(Duration.ofSeconds(1)));
        assertThat(captures.expire()).isEmpty();
        clock.advance(Duration.ofSeconds(1));

        assertThat(captures.expire()).extracting(CaptureRequests.Request::requestId).containsExactly("request-1");
        assertThat(captures.claim(MediaKind.VOICE, "request-1", "lobby", TARGET)).isEmpty();
    }

    @Test
    void onlyABackendGrantNamesATicketToAttach() {
        captures.track(new CaptureRequests.Request(MediaKind.VOICE, "flag-1", null, "member-1", "lobby", TARGET,
            CaptureRequesterKind.BACKEND, null, "ticket-7"));
        captures.track(new CaptureRequests.Request(MediaKind.VOICE, "core-1", "core-1", "member-1", "lobby", TARGET,
            CaptureRequesterKind.CORE, "instance", "ticket-8"));

        assertThat(captures.claim(MediaKind.VOICE, "flag-1", "lobby", TARGET).flatMap(CaptureGrant::ticketToAttach))
            .contains("ticket-7");
        assertThat(captures.claim(MediaKind.VOICE, "core-1", "lobby", TARGET).flatMap(CaptureGrant::ticketToAttach))
            .isEmpty();
    }

    @Test
    void eachRequesterHoldsABoundedNumberOfPendingCaptures() {
        for (int index = 0; index < NetworkLimits.PENDING_CAPTURES_PER_CORE; index++) {
            assertThat(captures.track(core(MediaKind.VOICE, "request-" + index))).isTrue();
        }

        assertThat(captures.track(core(MediaKind.VOICE, "one-more"))).isFalse();
        assertThat(captures.complete("request-0", "member-1", MediaKind.VOICE)).isPresent();
        assertThat(captures.track(core(MediaKind.VOICE, "one-more"))).isTrue();
    }

    @Test
    void onlyTheMemberARequestWentToCompletesIt() {
        captures.track(core(MediaKind.VOICE, "request-1"));

        assertThat(captures.complete("request-1", "member-2", MediaKind.VOICE)).isEmpty();
        assertThat(captures.complete("request-1", "member-1", MediaKind.VOICE)).isPresent();
    }

    @Test
    void aResultOfAnotherKindLeavesTheRequestPending() {
        captures.track(core(MediaKind.VOICE, "request-1"));

        assertThat(captures.complete("request-1", "member-1", MediaKind.REPLAY)).isEmpty();
        assertThat(captures.complete("request-1", "member-1", MediaKind.VOICE)).isPresent();
    }

    @Test
    void aVoiceRequestCanNoLongerBeClaimedOnceItsResultCouldArriveTooLate() {
        captures.track(core(MediaKind.VOICE, "request-1"));

        clock.advance(NetworkLimits.VOICE_CAPTURE_CLAIM_WINDOW);

        assertThat(captures.claim(MediaKind.VOICE, "request-1", "lobby", TARGET)).isEmpty();
        assertThat(captures.expire()).isEmpty();
    }

    @Test
    void theVoiceDeadlineLeavesTimeForAResultAfterTheLastClaim() {
        assertThat(NetworkLimits.VOICE_CAPTURE_DEADLINE).isGreaterThan(NetworkLimits.VOICE_CAPTURE_CLAIM_WINDOW);
    }

    @Test
    void theCapturesOfTheBackendAndOfTheOtherKindDoNotCountAgainstACore() {
        for (int index = 0; index < NetworkLimits.PENDING_CAPTURES_PER_CORE; index++) {
            captures.track(core(MediaKind.VOICE, "request-" + index));
        }

        assertThat(captures.track(core(MediaKind.REPLAY, "replay-1"))).isTrue();
        assertThat(captures.track(new CaptureRequests.Request(MediaKind.VOICE, "flag-1", null, "member-1", "lobby", TARGET,
            CaptureRequesterKind.BACKEND, null, null))).isTrue();
    }

    @Test
    void aClosedServerEndsTheCapturesOfBothKindsAndAClosedCoreDropsItsOwn() {
        captures.track(core(MediaKind.REPLAY, "replay-1"));
        captures.track(core(MediaKind.VOICE, "voice-1"));
        assertThat(captures.hostClosed("member-1")).extracting(CaptureRequests.Request::requestId)
            .containsExactly("replay-1", "voice-1");

        captures.track(core(MediaKind.REPLAY, "replay-2"));
        captures.coreClosed("core-1");
        assertThat(captures.hostClosed("member-1")).isEmpty();
    }

    @Test
    void aReplayStatusQueryIsAnsweredLikeACaptureButGrantsNoUploadAndTakesNoCaptureSlot() {
        for (int index = 0; index < NetworkLimits.PENDING_REPLAY_STATUS_QUERIES_PER_CORE; index++) {
            assertThat(captures.trackReplayStatusQuery(core(MediaKind.REPLAY, "status-" + index))).isTrue();
        }

        assertThat(captures.trackReplayStatusQuery(core(MediaKind.REPLAY, "one-more"))).isFalse();
        assertThat(captures.track(core(MediaKind.REPLAY, "replay-1"))).isTrue();
        assertThat(captures.claim(MediaKind.REPLAY, "status-0", "lobby", TARGET)).isEmpty();
        assertThat(captures.complete("status-0", "member-1", MediaKind.VOICE)).isEmpty();
        assertThat(captures.complete("status-0", "member-2", MediaKind.REPLAY)).isEmpty();
        assertThat(captures.complete("status-0", "member-1", MediaKind.REPLAY)).isPresent();
        assertThat(captures.complete("status-0", "member-1", MediaKind.REPLAY)).isEmpty();
    }

    @Test
    void aReplayStatusQueryEndsAfterSecondsAndWithEitherServer() {
        captures.trackReplayStatusQuery(core(MediaKind.REPLAY, "status-1"));
        captures.track(core(MediaKind.REPLAY, "replay-1"));
        clock.advance(NetworkLimits.REPLAY_STATUS_DEADLINE);
        assertThat(captures.expire()).extracting(CaptureRequests.Request::requestId).containsExactly("status-1");

        captures.trackReplayStatusQuery(core(MediaKind.REPLAY, "status-2"));
        assertThat(captures.hostClosed("member-1")).extracting(CaptureRequests.Request::requestId)
            .containsExactly("replay-1", "status-2");

        captures.trackReplayStatusQuery(core(MediaKind.REPLAY, "status-3"));
        captures.coreClosed("core-1");
        assertThat(captures.hostClosed("member-1")).isEmpty();
    }

    private static CaptureRequests.Request core(MediaKind kind, String requestId) {
        return new CaptureRequests.Request(kind, requestId, "core-1", "member-1", "lobby", TARGET,
            CaptureRequesterKind.CORE, "instance", null);
    }
}
