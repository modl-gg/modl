package gg.modl.minecraft.features.statwipe;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatWipeHandlerTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private final List<String> dispatched = new ArrayList<>();
    private final Set<String> failing = new HashSet<>();
    private final Set<String> refused = new HashSet<>();
    private final List<String> warnings = new ArrayList<>();

    @Test
    void anUnknownOrRefusedCommandFailsTheWipeAndNamesTheTemplate() {
        StatWipeHandler handler = handler("clearstats {player}");
        refused.add("clearstats Steve");

        assertFalse(handler.execute("Steve", PLAYER, "punish01"));
        assertEquals(Collections.singletonList("Stat-wipe command 'clearstats {player}' is unknown or was refused;"
                + " check stat-wipe-commands in server-features.yml"), warnings);

        refused.clear();
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        assertEquals(Arrays.asList("clearstats Steve", "clearstats Steve"), dispatched);
    }

    @Test
    void aWipeDeliveredAgainIsAcknowledgedWithoutRunningItsCommandsTwice() {
        StatWipeHandler handler = handler("eco reset {player} {uuid}");

        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));

        assertEquals(Collections.singletonList("eco reset Steve " + PLAYER), dispatched);
    }

    @Test
    void aRetryRunsOnlyTheCommandsThatFailedBefore() {
        StatWipeHandler handler = handler("eco take {player} 1000", "stats reset {player}");
        failing.add("stats reset Steve");

        assertFalse(handler.execute("Steve", PLAYER, "punish01"));

        failing.clear();
        assertTrue(handler.execute("Steve", PLAYER, "punish01"));

        assertEquals(Arrays.asList("eco take Steve 1000", "stats reset Steve", "stats reset Steve"), dispatched);
    }

    @Test
    void aServerWithoutCommandsHasNothingToWipe() {
        StatWipeHandler handler = handler();

        assertTrue(handler.execute("Steve", PLAYER, "punish01"));

        assertTrue(dispatched.isEmpty());
        assertTrue(warnings.isEmpty());
    }

    @Test
    void eachPunishmentRunsItsOwnWipe() {
        StatWipeHandler handler = handler("clearstats {player}");

        assertTrue(handler.execute("Steve", PLAYER, "punish01"));
        assertTrue(handler.execute("Steve", PLAYER, "punish02"));

        assertEquals(Arrays.asList("clearstats Steve", "clearstats Steve"), dispatched);
    }

    @Test
    void aWipeWithoutAWellFormedPunishmentIdIsRefused() {
        StatWipeHandler handler = handler("clearstats {player}");
        StringBuilder tooLong = new StringBuilder();
        for (int index = 0; index < 65; index++) tooLong.append('a');

        for (String id : Arrays.asList("", "   ", "bad\nid", "x\u0000y", tooLong.toString())) {
            assertFalse(handler.execute("Steve", PLAYER, id));
        }
        assertTrue(dispatched.isEmpty());
        assertEquals(Collections.nCopies(5, "Refused a stat wipe with an invalid punishment id"), warnings);
    }

    @Test
    void anImportedPunishmentIdIsWiped() {
        StatWipeHandler handler = handler("clearstats {player}");

        assertTrue(handler.execute("Steve", PLAYER, "ab.cd:1"));
        assertEquals(Collections.singletonList("clearstats Steve"), dispatched);
    }

    @Test
    void theLedgerForgetsTheOldestWipesBeyondItsCapacity() {
        StatWipeLedger ledger = new StatWipeLedger(2);
        ledger.recordSuccess("punish01", "clearstats {player}");
        ledger.recordSuccess("punish02", "clearstats {player}");
        ledger.recordSuccess("punish01", "eco reset {player}");
        ledger.recordSuccess("punish03", "clearstats {player}");

        assertEquals(new HashSet<>(Arrays.asList("clearstats {player}", "eco reset {player}")),
                ledger.succeededCommands("punish01"));
        assertTrue(ledger.succeededCommands("punish02").isEmpty());
        assertEquals(Collections.singleton("clearstats {player}"), ledger.succeededCommands("punish03"));
    }

    @Test
    void theCommandsAWipeDependsOnChangeOnlyWhenTheConfiguredListChanges() {
        ServerFeaturesConfig config = ServerFeaturesConfig.packaged().toBuilder()
                .statWipeCommands(Collections.singletonList("clearstats {player}")).build();
        StatWipeHandler handler = new StatWipeHandler(logger(), config, players());
        List<String> before = handler.commands();

        config.applyReloadableSettings(ServerFeaturesConfig.packaged().toBuilder()
                .statWipeCommands(new ArrayList<>(Collections.singletonList("clearstats {player}"))).build());
        assertEquals(before, handler.commands());

        config.applyReloadableSettings(ServerFeaturesConfig.packaged().toBuilder()
                .statWipeCommands(Collections.singletonList("eco reset {player}")).build());
        assertEquals(Collections.singletonList("clearstats {player}"), before);
        assertEquals(Collections.singletonList("eco reset {player}"), handler.commands());
    }

    private StatWipeHandler handler(String... commands) {
        return new StatWipeHandler(logger(),
                ServerFeaturesConfig.packaged().toBuilder().statWipeCommands(Arrays.asList(commands)).build(), players());
    }

    private FeaturePlayerProvider players() {
        return new FeaturePlayerProvider() {
            @Override public Collection<FeaturePlayer> getOnlinePlayers() { return Collections.emptyList(); }
            @Override public boolean isOnline(UUID uuid) { return false; }
            @Override public boolean dispatchConsoleCommand(String command) {
                dispatched.add(command);
                if (failing.contains(command)) throw new IllegalStateException("failed: " + command);
                return !refused.contains(command);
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
}
