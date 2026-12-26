package gg.modl.minecraft.features.statwipe;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.StatWipeAcknowledgeRequest;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FakeFeatureScheduler;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemberStatWipeHandlerTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private final List<String> commands = new ArrayList<>();
    private final List<StatWipeAcknowledgeRequest> acknowledged = new ArrayList<>();
    private final FakeFeatureScheduler scheduler = FakeFeatureScheduler.queued();
    private final List<String> warnings = new ArrayList<>();
    private CompletableFuture<Void> acknowledgement = CompletableFuture.completedFuture(null);
    private boolean acknowledgeFailsBeforeSending;
    private boolean commandsRefused;
    private final MemberStatWipeHandler handler = new MemberStatWipeHandler(
            new StatWipeHandler(logger(), config("eco reset {player} {uuid}"), players()), scheduler, this::httpClient,
            () -> "lobby", logger());

    @Test
    void aWipeRunsOnTheMainThreadAndIsAcknowledged() {
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        assertTrue(commands.isEmpty());

        scheduler.runMainThreadTasks();

        assertEquals(Collections.singletonList("eco reset Steve " + PLAYER), commands);
        assertEquals(1, acknowledged.size());
        assertEquals("lobby", acknowledged.get(0).getServerName());
    }

    @Test
    void aServerWithNothingToWipeAcknowledgesTheWipe() {
        ServerFeaturesConfig nothingToWipe = ServerFeaturesConfig.packaged().toBuilder()
                .statWipeCommands(Collections.emptyList()).build();
        MemberStatWipeHandler lobby = new MemberStatWipeHandler(new StatWipeHandler(logger(), nothingToWipe, players()),
                scheduler, this::httpClient, () -> "lobby", logger());

        assertTrue(lobby.execute("Steve", PLAYER, "punish01"));
        scheduler.runMainThreadTasks();

        assertTrue(commands.isEmpty());
        assertEquals(1, acknowledged.size());
        assertTrue(warnings.isEmpty());
    }

    @Test
    void aWipeThatAnotherServerKeepsPendingIsAcknowledgedAgainWithoutRunningItsCommands() {
        handler.execute("Steve", PLAYER, "punish01");
        scheduler.runMainThreadTasks();

        assertTrue(handler.execute("Steve", PLAYER, "punish01"));

        assertEquals(0, scheduler.mainThreadTasks());
        assertEquals(Collections.singletonList("eco reset Steve " + PLAYER), commands);
        assertEquals(2, acknowledged.size());
        assertEquals("punish01", acknowledged.get(1).getPunishmentId());
    }

    @Test
    void anAcknowledgementAlreadyBeingResentIsNotSentTwice() {
        handler.execute("Steve", PLAYER, "punish01");
        scheduler.runMainThreadTasks();
        acknowledgement = new CompletableFuture<>();

        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        assertFalse(handler.execute("Steve", PLAYER, "punish01"));

        assertEquals(2, acknowledged.size());
    }

    @Test
    void aWipeStillInFlightIsNotStartedTwice() {
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        assertFalse(handler.execute("Steve", PLAYER, "punish01"));
        assertEquals(1, scheduler.mainThreadTasks());
    }

    @Test
    void aFailedAcknowledgementLetsTheNextPushRetry() {
        acknowledgement = new CompletableFuture<>();
        acknowledgement.completeExceptionally(new IllegalStateException("offline"));
        handler.execute("Steve", PLAYER, "punish01");
        scheduler.runMainThreadTasks();

        acknowledgement = CompletableFuture.completedFuture(null);
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        scheduler.runMainThreadTasks();

        assertEquals(Collections.singletonList("eco reset Steve " + PLAYER), commands);
        assertEquals(2, acknowledged.size());
    }

    @Test
    void anAcknowledgementThatCannotBeSentLetsTheNextPushRetry() {
        acknowledgeFailsBeforeSending = true;
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        scheduler.runMainThreadTasks();

        acknowledgeFailsBeforeSending = false;
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        scheduler.runMainThreadTasks();

        assertEquals(Collections.singletonList("eco reset Steve " + PLAYER), commands);
        assertEquals(1, acknowledged.size());
    }

    @Test
    void aRefusedCommandIsNotAcknowledgedAndTheNextPushRetries() {
        commandsRefused = true;
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        scheduler.runMainThreadTasks();

        assertTrue(acknowledged.isEmpty());
        assertEquals(1, warnings.size());

        commandsRefused = false;
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        scheduler.runMainThreadTasks();

        assertEquals(Arrays.asList("eco reset Steve " + PLAYER, "eco reset Steve " + PLAYER), commands);
        assertEquals(1, acknowledged.size());
    }

    @Test
    void namesThatCouldInjectConsoleCommandsAreSkipped() {
        for (String name : Arrays.asList("Steve; op Steve", "a b", "", "abcdefghijklmnopq", "Steve\nop")) {
            assertFalse(handler.execute(name, PLAYER, "punish01"));
        }
        assertEquals(0, scheduler.mainThreadTasks());
        assertEquals(5, warnings.size());
    }

    @Test
    void malformedPunishmentIdsAreSkipped() {
        for (String id : Arrays.asList("", "   ", "bad\nid", "x\u0000y", repeat('a', 65))) {
            assertFalse(handler.execute("Steve", PLAYER, id));
        }
        assertEquals(0, scheduler.mainThreadTasks());
        assertEquals(5, warnings.size());
    }

    @Test
    void anImportedPunishmentIdIsWipedAndAcknowledged() {
        assertTrue(handler.execute("Steve", PLAYER, "ab.cd:1"));

        scheduler.runMainThreadTasks();

        assertEquals(Collections.singletonList("eco reset Steve " + PLAYER), commands);
        assertEquals(1, acknowledged.size());
        assertEquals("ab.cd:1", acknowledged.get(0).getPunishmentId());
    }

    private static String repeat(char character, int count) {
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < count; index++) builder.append(character);
        return builder.toString();
    }

    @Test
    void bedrockPlayersWithAFloodgatePrefixAreWipedAndAcknowledged() {
        assertTrue(handler.execute(".BedrockSteve", PLAYER, "punish01"));
        assertTrue(handler.execute("*Bedrock", PLAYER, "punish02"));
        assertTrue(handler.execute("+Bedrock", PLAYER, "punish03"));

        scheduler.runMainThreadTasks();

        assertEquals(Arrays.asList("eco reset .BedrockSteve " + PLAYER, "eco reset *Bedrock " + PLAYER,
                "eco reset +Bedrock " + PLAYER), commands);
        assertEquals(3, acknowledged.size());
    }

    @Test
    void theConsoleSinkRefusesUnsafeNamesWhicheverPathCallsIt() {
        StatWipeHandler direct = new StatWipeHandler(logger(), config("eco reset {player}"), players());

        assertFalse(direct.execute("Steve; op Steve", PLAYER, "punish01"));
        assertTrue(direct.execute(".Bedrock", PLAYER, "punish01"));
        assertEquals(Collections.singletonList("eco reset .Bedrock"), commands);
    }

    private ModlHttpClient httpClient() {
        return (ModlHttpClient) Proxy.newProxyInstance(ModlHttpClient.class.getClassLoader(), new Class<?>[] {ModlHttpClient.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("acknowledgeStatWipe")) throw new UnsupportedOperationException(method.getName());
                    if (acknowledgeFailsBeforeSending) throw new UnsupportedOperationException("unsent");
                    acknowledged.add((StatWipeAcknowledgeRequest) args[0]);
                    return acknowledgement;
                });
    }

    private FeaturePlayerProvider players() {
        return new FeaturePlayerProvider() {
            @Override public Collection<FeaturePlayer> getOnlinePlayers() { return Collections.emptyList(); }
            @Override public boolean isOnline(UUID uuid) { return false; }
            @Override public boolean dispatchConsoleCommand(String command) {
                commands.add(command);
                return !commandsRefused;
            }
        };
    }

    private PluginLogger logger() {
        return new PluginLogger() {
            @Override public void info(String message) { }
            @Override public void warning(String message) { warnings.add(message); }
            @Override public void severe(String message) { }
        };
    }

    private static ServerFeaturesConfig config(String command) {
        return ServerFeaturesConfig.packaged().toBuilder().statWipeCommands(Collections.singletonList(command)).build();
    }
}
