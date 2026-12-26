package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.request.StatWipeAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginStatWipesTest {
    private static final SyncResponse.PendingStatWipe WIPE =
            new SyncResponse.PendingStatWipe("0f8fad5b-d9cb-469f-a165-70867728950e", "Steve", "punish01");
    private static final SyncResponse.PendingStatWipe OTHER_WIPE =
            new SyncResponse.PendingStatWipe("0f8fad5b-d9cb-469f-a165-70867728950e", "Steve", "punish02");

    private final List<StatWipeAcknowledgeRequest> acknowledged = new ArrayList<>();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final ScriptedExecutor executor = new ScriptedExecutor();
    private long now = 1_000L;
    private final LoginStatWipes statWipes = new LoginStatWipes(TestHttpClients.connected(new FakeModlHttpClient() {
        @Override
        public CompletableFuture<Void> acknowledgeStatWipe(StatWipeAcknowledgeRequest request) {
            acknowledged.add(request);
            return CompletableFuture.completedFuture(null);
        }
    }), logger, () -> now);

    @Test
    void withoutAnExecutorNothingStartsAndThePlayerIsNotKeptOut() {
        assertFalse(statWipes.start(Collections.singletonList(WIPE)));
    }

    @Test
    void aDueWipeStartsAndIsAcknowledgedOnceItRan() {
        statWipes.use(executor);

        assertTrue(statWipes.start(Collections.singletonList(WIPE)));

        assertEquals(Collections.singletonList("punish01"), executor.started);
        assertEquals(1, acknowledged.size());
        assertEquals("punish01", acknowledged.get(0).getPunishmentId());
        assertEquals("survival", acknowledged.get(0).getServerName());
    }

    @Test
    void aWipeThatFailedDoesNotKeepThePlayerOutAtTheNextLogin() {
        statWipes.use(executor);
        executor.outcome = StatWipeOutcome.FAILED;

        assertTrue(statWipes.start(Collections.singletonList(WIPE)));
        assertFalse(statWipes.start(Collections.singletonList(WIPE)));
        assertFalse(statWipes.start(Collections.singletonList(WIPE)));

        assertEquals(Collections.singletonList("punish01"), executor.started);
        assertEquals(Collections.singletonList("[stat-wipe] Failed for Steve; it stays pending without keeping the player out"),
                logger.warnings());
        assertTrue(acknowledged.isEmpty());
    }

    @Test
    void aFailedWipeRunsAgainOnceTheConditionsItFailedUnderChanged() {
        statWipes.use(executor);
        executor.outcome = StatWipeOutcome.FAILED;
        statWipes.start(Collections.singletonList(WIPE));

        executor.conditions = conditions("eco reset {player}");
        executor.outcome = StatWipeOutcome.EXECUTED;

        assertTrue(statWipes.start(Collections.singletonList(WIPE)));
        assertEquals(Arrays.asList("punish01", "punish01"), executor.started);
        assertEquals(1, acknowledged.size());
    }

    @Test
    void aWipeThatReachedNoServerRunsAgainOnceTheSameServersAreBack() {
        statWipes.use(executor);
        executor.conditions = conditions("lobby", "survival");
        executor.outcome = StatWipeOutcome.UNREACHABLE;
        assertTrue(statWipes.start(Collections.singletonList(WIPE)));

        executor.conditions = StatWipeConditions.NO_SERVERS;
        assertFalse(statWipes.start(Collections.singletonList(WIPE)));

        executor.conditions = conditions("lobby", "survival");
        executor.outcome = StatWipeOutcome.DELEGATED;
        assertTrue(statWipes.start(Collections.singletonList(WIPE)));

        assertEquals(Arrays.asList("punish01", "punish01"), executor.started);
        assertEquals(Collections.singletonList("[stat-wipe] Failed for Steve; it stays pending without keeping the player out"),
                logger.warnings());
    }

    @Test
    void aWipeThatSucceededAfterAFailureIsRetriedAgainIfItIsStillPending() {
        statWipes.use(executor);
        executor.outcome = StatWipeOutcome.FAILED;
        statWipes.start(Collections.singletonList(WIPE));
        executor.conditions = conditions("eco reset {player}");
        executor.outcome = StatWipeOutcome.EXECUTED;
        statWipes.start(Collections.singletonList(WIPE));

        executor.conditions = conditions("clearstats {player}");

        assertTrue(statWipes.start(Collections.singletonList(WIPE)));
        assertEquals(3, executor.started.size());
    }

    @Test
    void anotherDueWipeStillAsksThePlayerToRelogWhileAFailedOneWaits() {
        statWipes.use(executor);
        executor.outcome = StatWipeOutcome.FAILED;
        statWipes.start(Collections.singletonList(WIPE));
        executor.outcome = StatWipeOutcome.EXECUTED;

        assertTrue(statWipes.start(Arrays.asList(WIPE, OTHER_WIPE)));

        assertEquals(Arrays.asList("punish01", "punish02"), executor.started);
    }

    @Test
    void aDelegatedWipeKeepsThePlayerOutForThirtySecondsAndIsHandedOverAtEveryLogin() {
        statWipes.use(executor);
        executor.outcome = StatWipeOutcome.DELEGATED;

        assertTrue(statWipes.start(Collections.singletonList(WIPE)));
        now += DelegatedStatWipes.REFUSAL_WINDOW_MILLIS - 1;
        assertTrue(statWipes.start(Collections.singletonList(WIPE)));
        assertTrue(logger.warnings().isEmpty());

        now += 1;
        assertFalse(statWipes.start(Collections.singletonList(WIPE)));
        assertFalse(statWipes.start(Collections.singletonList(WIPE)));

        assertEquals(Collections.nCopies(4, "punish01"), executor.started);
        assertEquals(Collections.singletonList("[stat-wipe] Failed for Steve; it stays pending without keeping the player out"),
                logger.warnings());
        assertTrue(acknowledged.isEmpty());
    }

    @Test
    void aWipeThatRanAfterItWasHandedOverStartsItsWindowAgain() {
        statWipes.use(executor);
        executor.outcome = StatWipeOutcome.DELEGATED;
        statWipes.start(Collections.singletonList(WIPE));
        now += DelegatedStatWipes.REFUSAL_WINDOW_MILLIS;
        executor.outcome = StatWipeOutcome.EXECUTED;
        statWipes.start(Collections.singletonList(WIPE));

        executor.outcome = StatWipeOutcome.DELEGATED;

        assertTrue(statWipes.start(Collections.singletonList(WIPE)));
    }

    @Test
    void theFailureRecordForgetsTheOldestWipesBeyondItsCapacity() {
        FailedStatWipes failures = new FailedStatWipes(2);
        failures.recordFailure("punish01", conditions("a"));
        failures.recordFailure("punish02", conditions("a"));
        failures.recordFailure("punish01", conditions("a"));
        failures.recordFailure("punish03", conditions("a"));

        assertTrue(failures.failedUnder("punish01", conditions("a")));
        assertFalse(failures.failedUnder("punish02", conditions("a")));
        assertTrue(failures.failedUnder("punish03", conditions("a")));
        assertFalse(failures.failedUnder("punish03", conditions("b")));

        failures.forget("punish03");
        assertFalse(failures.failedUnder("punish03", conditions("a")));
    }

    @Test
    void conditionsKeepTheValuesTheyWereBuiltFrom() {
        List<String> commands = new ArrayList<>(Collections.singletonList("clearstats {player}"));
        StatWipeConditions built = StatWipeConditions.of(commands);

        commands.add("eco reset {player}");

        assertEquals(conditions("clearstats {player}"), built);
        assertNotEquals(built, StatWipeConditions.of(commands));
    }

    private static StatWipeConditions conditions(String... values) {
        return StatWipeConditions.of(Arrays.asList(values));
    }

    private static final class ScriptedExecutor implements StatWipeExecutor {
        private final List<String> started = new ArrayList<>();
        private StatWipeOutcome outcome = StatWipeOutcome.EXECUTED;
        private StatWipeConditions conditions = conditions("clearstats {player}");

        @Override
        public void executeStatWipe(String username, String uuid, String punishmentId, StatWipeCallback callback) {
            started.add(punishmentId);
            callback.onComplete(outcome, outcome == StatWipeOutcome.FAILED || outcome == StatWipeOutcome.UNREACHABLE ? null : "survival");
        }

        @Override
        public StatWipeConditions attemptConditions() {
            return conditions;
        }
    }
}
