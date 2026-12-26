package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FakeFeatureScheduler;
import gg.modl.voice.format.VoiceCaptureLimits;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceExemptionsTest {
    private static final UUID STAFF = new UUID(0L, 1L);
    private static final UUID FLAGGED = new UUID(0L, 2L);
    private static final UUID PLAYER = new UUID(0L, 3L);
    private static final UUID ARRIVING = new UUID(0L, 4L);

    private final Map<UUID, Boolean> decided = new HashMap<>();
    private final List<Collection<UUID>> queries = new ArrayList<>();
    private final Set<UUID> online = new LinkedHashSet<>();
    private final FakeFeatureScheduler scheduler = FakeFeatureScheduler.inline();
    private final Set<UUID> exempt = Collections.singleton(FLAGGED);
    private Set<UUID> unplaced = Collections.emptySet();
    private @Nullable CompletableFuture<VoiceExemptionStatus> held;
    private boolean answering = true;
    private long period = 1L;
    private long now;
    private final VoiceExemptions exemptions = new VoiceExemptions(scheduler, new FixedOnlinePlayers(online), STAFF::equals,
            () -> new RecordingExemptionApi(queries, this::answer), decided::put, () -> period, () -> now,
            PluginLogger.fromJul(Logger.getLogger("modl-test")));

    @Test
    void aPermissionOrTheBackendFlagExemptsAndEveryoneElseIsBuffered() {
        Collections.addAll(online, STAFF, FLAGGED, PLAYER);

        exemptions.start();
        nextSecond();

        assertEquals(true, decided.get(STAFF));
        assertEquals(true, decided.get(FLAGGED));
        assertEquals(false, decided.get(PLAYER));
    }

    @Test
    void whileNothingListensNobodyIsAskedAbout() {
        Collections.addAll(online, STAFF, PLAYER);
        period = VoiceExemptions.NOT_LISTENING;
        exemptions.start();
        exemptions.playerJoined(PLAYER);

        seconds(120);

        assertTrue(queries.isEmpty());
        assertTrue(decided.isEmpty());
    }

    @Test
    void everyoneIsCheckedWhenListeningStartsAndEveryMinuteAfterwards() {
        Collections.addAll(online, PLAYER, FLAGGED);
        period = VoiceExemptions.NOT_LISTENING;
        exemptions.start();
        nextSecond();

        period = 1L;
        nextSecond();
        assertEquals(1, queries.size());

        seconds(59);
        assertEquals(1, queries.size());
        nextSecond();
        assertEquals(2, queries.size());
        assertEquals(online, new HashSet<>(queries.get(1)));
    }

    @Test
    void everyoneIsCheckedAgainWhenListeningStoppedAndStartedBetweenTwoChecks() {
        online.add(PLAYER);
        exemptions.start();
        nextSecond();

        period = 2L;
        nextSecond();

        assertEquals(2, queries.size());
    }

    @Test
    void anAnswerFromBeforeListeningStartedAgainIsIgnored() {
        online.add(PLAYER);
        held = new CompletableFuture<>();
        exemptions.start();
        nextSecond();

        period = 2L;
        held.complete(new VoiceExemptionStatus(Collections.<UUID>emptySet(), Collections.<UUID>emptySet()));

        assertTrue(decided.isEmpty());
    }

    @Test
    void aPlayerTheBackendCannotPlaceYetStaysUnknownUntilItCan() {
        Collections.addAll(online, PLAYER, ARRIVING);
        unplaced = Collections.singleton(ARRIVING);
        exemptions.start();
        nextSecond();

        assertFalse(decided.containsKey(ARRIVING));
        assertEquals(false, decided.get(PLAYER));

        unplaced = Collections.emptySet();
        nextSecond();

        assertEquals(Collections.singletonList(ARRIVING), queries.get(1));
        assertEquals(false, decided.get(ARRIVING));
    }

    @Test
    void withoutAnAnswerOnlyPermissionHoldersAreDecided() {
        Collections.addAll(online, STAFF, PLAYER);
        answering = false;

        exemptions.start();
        nextSecond();

        assertEquals(true, decided.get(STAFF));
        assertFalse(decided.containsKey(PLAYER));
    }

    @Test
    void largeServersAreAskedInBoundedBatches() {
        for (int index = 0; index < VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS + 1; index++) online.add(new UUID(1L, index));

        exemptions.start();
        nextSecond();

        assertEquals(2, queries.size());
        assertTrue(queries.get(0).size() <= VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS);
        assertEquals(online.size(), decided.size());
    }

    @Test
    void playersWhoJoinTogetherAreAskedInOneQueryOnTheNextCheck() {
        exemptions.start();
        nextSecond();
        Collections.addAll(online, PLAYER, ARRIVING, FLAGGED);

        exemptions.playerJoined(PLAYER);
        exemptions.playerJoined(ARRIVING);
        exemptions.playerJoined(FLAGGED);
        exemptions.playerJoined(STAFF);
        assertTrue(queries.isEmpty());

        nextSecond();

        assertEquals(1, queries.size());
        assertEquals(online, new HashSet<>(queries.get(0)));
        assertEquals(false, decided.get(PLAYER));
        assertEquals(true, decided.get(FLAGGED));
        assertFalse(decided.containsKey(STAFF));

        nextSecond();
        assertEquals(1, queries.size());
    }

    @Test
    void aPanelThatDoesNotAnswerIsAskedAgainAfterGrowingDelays() {
        online.add(PLAYER);
        answering = false;
        exemptions.start();
        nextSecond();
        assertEquals(1, queries.size());

        nextSecond();
        assertEquals(2, queries.size());
        seconds(1);
        assertEquals(2, queries.size());
        seconds(1);
        assertEquals(3, queries.size());
        seconds(3);
        assertEquals(3, queries.size());
        seconds(1);
        assertEquals(4, queries.size());

        seconds(3_600);
        int duringTheOutage = queries.size();
        assertTrue(duringTheOutage < 4 + 2 * 60 + 5, () -> "asked " + duringTheOutage + " times in an hour");
    }

    @Test
    void anAnswerEndsTheRetriesAndANewJoinStartsWithAShortDelayAgain() {
        online.add(PLAYER);
        answering = false;
        exemptions.start();
        seconds(8);
        answering = true;
        seconds(8);
        assertEquals(false, decided.get(PLAYER));
        int answered = queries.size();
        seconds(10);
        assertEquals(answered, queries.size());

        online.add(ARRIVING);
        answering = false;
        exemptions.playerJoined(ARRIVING);
        nextSecond();
        answering = true;
        nextSecond();

        assertEquals(answered + 2, queries.size());
        assertEquals(false, decided.get(ARRIVING));
    }

    @Test
    void afterTheStopNobodyIsAskedAbout() {
        online.add(PLAYER);
        exemptions.start();
        nextSecond();
        exemptions.stop();

        exemptions.playerJoined(PLAYER);
        seconds(120);

        assertEquals(1, queries.size());
        assertEquals(0, scheduler.timers());
    }

    private void nextSecond() {
        seconds(1);
    }

    private void seconds(int count) {
        for (int second = 0; second < count; second++) {
            now += 1_000L;
            scheduler.runTimers();
        }
    }

    private CompletableFuture<VoiceExemptionStatus> answer(Collection<UUID> players) {
        CompletableFuture<VoiceExemptionStatus> later = held;
        if (later != null) return later;
        if (!answering) {
            CompletableFuture<VoiceExemptionStatus> failed = new CompletableFuture<>();
            failed.completeExceptionally(new IllegalStateException("offline"));
            return failed;
        }
        Set<UUID> exemptAsked = new HashSet<>(exempt);
        exemptAsked.retainAll(players);
        Set<UUID> unplacedAsked = new HashSet<>(unplaced);
        unplacedAsked.retainAll(players);
        return CompletableFuture.completedFuture(new VoiceExemptionStatus(exemptAsked, unplacedAsked));
    }
}
