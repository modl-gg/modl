package gg.modl.minecraft.features.staffmode;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.config.HotbarAction;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.freeze.FreezeCore;
import gg.modl.minecraft.features.freeze.FreezeOps;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.custody.CustodyRecord;
import gg.modl.minecraft.features.staffmode.custody.CustodyStore;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionKind;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FakeFeatureScheduler;
import gg.modl.minecraft.features.TeleportOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffModeCoreTest {

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @TempDir
    Path tempDir;

    private final FakeStaffModeOps ops = new FakeStaffModeOps();
    private final FakeFeatureScheduler scheduler = ops.scheduler();
    private final FeaturesLocaleManager localeManager = new FeaturesLocaleManager(new LocaleManager());

    private final RecordingActionSender actions = new RecordingActionSender();
    private final InMemoryStartingLocationStore store = new InMemoryStartingLocationStore();
    private final InMemoryCustodyStore custodyStore = new InMemoryCustodyStore();
    private final FreezeCore freezeCore = new FreezeCore(localeManager, new NoOpFreezeOps());

    private StaffModeCore newCore(StaffModeConfig config) {
        StaffModeCore core = new StaffModeCore(config, localeManager, logger, scheduler, freezeCore, ops, ops,
                new StaffModePersistence(store, custodyStore), actions, () -> "Lobby");
        core.start();
        return core;
    }

    @Test
    void enterStaffModeSavesSnapshotAndSetsCreative() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");

        core.enterStaffMode(staff);

        assertTrue(core.isInStaffMode(staff));
        assertTrue(ops.holdsBelongings(staff));
        assertEquals(1, ops.saved.size());
        assertTrue(ops.gameModes.contains(StaffGameMode.CREATIVE));
    }

    @Test
    void offlineExitRestoresSnapshotOnRejoin() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);

        ops.online.remove(staff);
        core.exitStaffMode(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(ops.holdsBelongings(staff));
        assertTrue(ops.restored.isEmpty());

        ops.online.add(staff);
        core.handlePlayerJoin(staff);

        assertTrue(ops.restored.contains(staff));
        assertFalse(ops.holdsBelongings(staff));
    }

    @Test
    void offlineEnterAppliesSetupOnJoin() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        core.enterStaffMode(staff);
        ops.connect(staff, "Staffer");

        core.handlePlayerJoin(staff);

        assertTrue(core.isInStaffMode(staff));
        assertTrue(ops.holdsBelongings(staff));
        assertTrue(ops.saved.contains(staff));
        assertTrue(ops.gameModes.contains(StaffGameMode.CREATIVE));
    }

    @Test
    void regularJoinDoesNotReapplySetupForActiveStaffWithSnapshot() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);

        ops.saved.clear();
        ops.gameModes.clear();
        ops.restored.clear();

        core.handlePlayerJoin(staff);

        assertTrue(ops.saved.isEmpty());
        assertTrue(ops.gameModes.isEmpty());
        assertTrue(ops.restored.isEmpty());
    }

    @Test
    void staffModeRestrictsAndLocksTheInventory() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");

        core.enterStaffMode(staff);

        assertTrue(core.isRestricted(staff));
        assertTrue(core.locksInventory(staff));
    }

    @Test
    void heldBelongingsRestrictAndLockTheInventoryAfterStaffModeEnds() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.online.remove(staff);

        core.exitStaffMode(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(core.isRestricted(staff));
        assertTrue(core.locksInventory(staff));
    }

    @Test
    void freezingLocksTheInventoryWithoutRestricting() throws IOException {
        StaffModeCore core = newCore(config());
        UUID player = UUID.randomUUID();
        ops.connect(player, "Player");

        freezeCore.freeze(player);

        assertFalse(core.isRestricted(player));
        assertTrue(core.locksInventory(player));
    }

    @Test
    void anUnaffectedPlayerIsNeitherRestrictedNorLocked() throws IOException {
        StaffModeCore core = newCore(config());
        UUID player = UUID.randomUUID();
        ops.connect(player, "Player");

        assertFalse(core.isRestricted(player));
        assertFalse(core.locksInventory(player));
    }

    @Test
    void enteringStaffModeNoLongerVanishesByItself() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");

        core.enterStaffMode(staff);

        assertFalse(core.isVanished(staff));
    }

    @Test
    void appliedVanishHidesStaffFromNonStaffObservers() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(observer, "Observer");
        core.enterStaffMode(staff);

        core.applyVanish(staff, true);

        assertTrue(core.isVanished(staff));
        assertTrue(ops.hideCalls.contains(observer + "<-" + staff));
    }

    @Test
    void aPlayerTheNetworkHasVanishedIsHiddenAsTheyJoin() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ops.connect(observer, "Observer");
        core.expectVanishedOnArrival(Set.of(staff));
        ops.connect(staff, "Staffer");

        core.handlePlayerJoin(staff);

        assertTrue(core.isVanished(staff));
        assertTrue(ops.hideCalls.contains(observer + "<-" + staff));
    }

    @Test
    void vanishedStaffLeaveWithoutBeingShown() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(UUID.randomUUID(), "Observer");
        core.applyVanish(staff, true);

        core.handlePlayerQuit(staff);

        assertTrue(ops.showCalls.isEmpty());
        assertFalse(core.isVanished(staff));
    }

    @Test
    void vanishEndingWhileTheConnectionClosesNeitherShowsNorAnnouncesTheStaffMember() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(UUID.randomUUID(), "Observer");
        core.applyVanish(staff, true);
        ops.closing.add(staff);

        core.applyVanish(staff, false);

        assertTrue(ops.showCalls.isEmpty());
        assertTrue(core.isUnseen(staff));
    }

    @Test
    void staffWhoLeftVanishedAreShownWhenTheyComeBackVisible() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(observer, "Observer");
        core.applyVanish(staff, true);
        ops.online.remove(staff);
        core.handlePlayerQuit(staff);
        ops.connect(staff, "Staffer");

        core.handlePlayerJoin(staff);

        assertTrue(ops.showCalls.contains(observer + "<-" + staff));
        assertFalse(core.isUnseen(staff));
    }

    @Test
    void deathMessagesAreHiddenForVanishedVictimsAndKillers() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(player, "Observer");
        Set<UUID> nobody = Collections.emptySet();
        assertFalse(core.hidesDeathMessage(staff, nobody, NameMention.in("Staffer drowned")));
        core.applyVanish(staff, true);

        assertTrue(core.hidesDeathMessage(staff, nobody, NameMention.in("Staffer drowned")));
        assertTrue(core.hidesDeathMessage(player, Collections.singleton(staff), NameMention.in("Observer was slain by Wolf")));
        assertTrue(core.hidesDeathMessage(player, nobody, NameMention.in("Observer was doomed to fall by Staffer")));
        assertFalse(core.hidesDeathMessage(player, nobody, NameMention.in("Observer was slain by Staffer_2")));
        assertTrue(core.hidesDeathMessage(player, nobody, NameMention.in("§eObserver §7fell while escaping §cStaffer§7.")));
        assertFalse(core.hidesDeathMessage(player, nobody, NameMention.in(null)));

        core.hideVanishedDeaths(false);
        assertFalse(core.hidesDeathMessage(staff, Collections.singleton(staff), NameMention.in("Staffer drowned")));
    }

    @Test
    void aPlayerAnEarlierCoreHidIsShownAgainWhenTheyJoinVisible() throws IOException {
        StaffModeCore beforeReload = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(observer, "Observer");
        beforeReload.applyVanish(staff, true);
        beforeReload.handlePlayerQuit(staff);
        ops.online.remove(staff);
        beforeReload.shutdown(false);
        StaffModeCore afterReload = newCore(config());
        ops.showCalls.clear();

        ops.connect(staff, "Staffer");
        afterReload.handlePlayerJoin(staff);

        assertTrue(ops.showCalls.contains(observer + "<-" + staff));
    }

    @Test
    void aServerStopLeavesVanishedPlayersHiddenUntilTheyAreDisconnected() throws IOException {
        StaffModeCore stopping = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(observer, "Observer");
        stopping.applyVanish(staff, true);

        stopping.shutdown(true);
        assertTrue(stopping.isUnseen(staff));
        assertFalse(ops.showCalls.contains(observer + "<-" + staff));

        stopping.shutdown(false);
        assertTrue(ops.showCalls.contains(observer + "<-" + staff));
    }

    @Test
    void aPlayerTheNetworkHasVanishedIsKnownToArriveVanishedBeforeTheyJoin() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID visible = UUID.randomUUID();
        core.expectVanishedOnArrival(Set.of(staff));

        assertTrue(core.arrivesVanished(staff));
        assertFalse(core.arrivesVanished(visible));
    }

    @Test
    void aPlayerTheNetworkHasNotVanishedJoinsVisible() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ops.connect(observer, "Observer");
        core.expectVanishedOnArrival(Set.of(observer));
        ops.connect(staff, "Staffer");

        core.handlePlayerJoin(staff);

        assertFalse(core.isVanished(staff));
        assertFalse(ops.hideCalls.contains(observer + "<-" + staff));
    }

    @Test
    void advancementsAreAnnouncedOnlyOutsideStaffModeAndVanish() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID vanishedStaff = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(vanishedStaff, "Hidden");
        ops.connect(player, "Player");

        core.enterStaffMode(staff);
        core.applyVanish(vanishedStaff, true);

        assertFalse(core.announcesAdvancements(staff));
        assertFalse(core.announcesAdvancements(vanishedStaff));
        assertTrue(core.announcesAdvancements(player));
    }

    @Test
    void aJoiningViewerIsHiddenFromVanishedPlayersOnTheVanishedPlayersThread() throws IOException {
        StaffModeCore core = newCore(config());
        UUID hidden = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        ops.connect(hidden, "Hidden");
        core.applyVanish(hidden, true);
        ops.connect(viewer, "Viewer");
        ops.visibilityChangeThreads.clear();

        core.handlePlayerJoin(viewer);

        assertEquals(List.of("hide " + viewer + "<-" + hidden + " on " + hidden, "show " + hidden + "<-" + viewer + " on null"),
                ops.visibilityChangeThreads);
    }

    @Test
    void staffModeShowsAndHidesVanishedPlayersOnTheVanishedPlayersThread() throws IOException {
        StaffModeCore core = newCore(config());
        UUID hidden = UUID.randomUUID();
        UUID staff = UUID.randomUUID();
        ops.connect(hidden, "Hidden");
        ops.connect(staff, "Staffer");
        core.applyVanish(hidden, true);
        ops.visibilityChangeThreads.clear();

        core.enterStaffMode(staff);
        core.exitStaffMode(staff);

        assertEquals(List.of(
                "show " + staff + "<-" + hidden + " on " + hidden,
                "hide " + staff + "<-" + hidden + " on " + hidden), ops.visibilityChangeThreads);
    }

    @Test
    void quitRestoresSnapshotAndClearsStaffState() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);

        core.handlePlayerQuit(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(ops.restored.contains(staff));
        assertFalse(ops.holdsBelongings(staff));
    }

    @Test
    void exitReturnsTheStaffMemberToWhereStaffModeStarted() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.positions.put(staff, "base");
        core.enterStaffMode(staff);
        ops.positions.put(staff, "suspect");

        core.exitStaffMode(staff);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
        assertFalse(store.saved.containsKey(staff));
    }

    @Test
    void quitKeepsTheStartingLocationUntilTheStaffMemberJoinsAgain() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.positions.put(staff, "base");
        core.enterStaffMode(staff);
        ops.positions.put(staff, "suspect");

        core.handlePlayerQuit(staff);
        ops.online.remove(staff);

        assertTrue(ops.returnedToStart.isEmpty());
        assertTrue(store.saved.containsKey(staff));
        assertFalse(ops.holdsBelongings(staff));

        ops.online.add(staff);
        core.handlePlayerJoin(staff);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
        assertFalse(store.saved.containsKey(staff));
        assertEquals(1, ops.restored.size());
    }

    @Test
    void rejoiningInStaffModeKeepsTheOriginalStartingLocation() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.positions.put(staff, "base");
        core.enterStaffMode(staff);
        ops.positions.put(staff, "suspect");
        core.handlePlayerQuit(staff);
        ops.online.remove(staff);
        core.enterStaffMode(staff);

        ops.online.add(staff);
        core.handlePlayerJoin(staff);

        assertTrue(core.isInStaffMode(staff));
        assertTrue(ops.returnedToStart.isEmpty());

        ops.positions.put(staff, "elsewhere");
        core.exitStaffMode(staff);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
    }

    @Test
    void shutdownKeepsTheStartingLocationsOfStaffWhoLeft() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        core.handlePlayerQuit(staff);
        ops.online.remove(staff);

        core.shutdown(false);

        assertTrue(store.saved.containsKey(staff));
        assertFalse(ops.holdsBelongings(staff));
        assertTrue(logger.severe.isEmpty());
    }

    @Test
    void staffWhoLeftReturnOnTheirFirstJoinAfterARestart() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore beforeRestart = newCore(config);
        UUID staff = staffInStaffModeAwayFromBase(beforeRestart);
        beforeRestart.handlePlayerQuit(staff);
        ops.online.remove(staff);
        beforeRestart.shutdown(false);

        StaffModeCore afterRestart = newCore(config);
        assertTrue(ops.returnedToStart.isEmpty());
        ops.online.add(staff);
        afterRestart.handlePlayerJoin(staff);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void aCrashInStaffModeStillReturnsTheStaffMember() throws IOException {
        StaffModeConfig config = config();
        UUID staff = staffInStaffModeAwayFromBase(newCore(config));
        ops.snapshots.clear();
        ops.online.remove(staff);

        StaffModeCore afterCrash = newCore(config);
        ops.online.add(staff);
        afterCrash.handlePlayerJoin(staff);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void aReloadReturnsOnlineStaffWhoseTeleportDidNotFinishBeforeShutdown() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore beforeReload = newCore(config);
        UUID staff = staffInStaffModeAwayFromBase(beforeReload);
        ops.teleportResult = new CompletableFuture<>();
        beforeReload.shutdown(false);
        assertTrue(store.saved.containsKey(staff));

        ops.teleportResult = CompletableFuture.completedFuture(TeleportOutcome.MOVED);
        newCore(config);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void aReturnRefusedDuringShutdownIsTriedAgainAfterTheReload() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore beforeReload = newCore(config);
        UUID staff = staffInStaffModeAwayFromBase(beforeReload);
        ops.teleportResult = CompletableFuture.completedFuture(TeleportOutcome.REFUSED);
        beforeReload.shutdown(false);
        assertTrue(store.saved.containsKey(staff));

        ops.teleportResult = CompletableFuture.completedFuture(TeleportOutcome.MOVED);
        newCore(config);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
    }

    @Test
    void shutdownReturnsOnlineStaffBeforeTheLastSave() throws IOException {
        StaffModeCore core = newCore(config());
        staffInStaffModeAwayFromBase(core);

        core.shutdown(false);

        assertEquals(Arrays.asList("base"), ops.returnedToStart);
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void enteringAgainWhileTheReturnIsStillTeleportingKeepsTheOriginalPlace() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = staffInStaffModeAwayFromBase(core);
        CompletableFuture<TeleportOutcome> unfinished = new CompletableFuture<>();
        ops.teleportResult = unfinished;
        core.exitStaffMode(staff);

        core.enterStaffMode(staff);
        unfinished.complete(TeleportOutcome.MOVED);
        assertTrue(store.saved.containsKey(staff));
        ops.positions.put(staff, "elsewhere");
        ops.teleportResult = CompletableFuture.completedFuture(TeleportOutcome.MOVED);
        core.exitStaffMode(staff);

        assertEquals(Arrays.asList("base", "base"), ops.returnedToStart);
        assertTrue(store.saved.isEmpty());
    }

    private UUID staffInStaffModeAwayFromBase(StaffModeCore core) {
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.positions.put(staff, "base");
        core.enterStaffMode(staff);
        ops.positions.put(staff, "suspect");
        return staff;
    }

    @Test
    void exitRestoresSnapshotWhenScoreboardTeardownFails() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.scoreboardRemovalFails = true;

        core.exitStaffMode(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(ops.restored.contains(staff));
        assertFalse(ops.holdsBelongings(staff));
    }

    @Test
    void quitRestoresSnapshotWhenScoreboardTeardownFails() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        core.applyVanish(staff, true);
        ops.scoreboardRemovalFails = true;

        core.handlePlayerQuit(staff);

        assertTrue(ops.restored.contains(staff));
        assertFalse(core.isVanished(staff));
        assertFalse(ops.holdsBelongings(staff));
    }

    @Test
    void shutdownRestoresEveryStaffMemberWhenScoreboardTeardownFails() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ops.connect(first, "First");
        ops.connect(second, "Second");
        core.enterStaffMode(first);
        core.enterStaffMode(second);
        ops.scoreboardRemovalFails = true;

        core.shutdown(false);

        assertTrue(ops.restored.contains(first));
        assertTrue(ops.restored.contains(second));
        assertFalse(core.isInStaffMode(first));
        assertFalse(core.isInStaffMode(second));
    }

    @Test
    void quitKeepsBelongingsWhenRestoreFails() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.restoreFails = true;

        core.handlePlayerQuit(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(ops.holdsBelongings(staff));
    }

    @Test
    void rejoinAfterFailedRestoreReturnsBelongings() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.restoreFails = true;
        core.handlePlayerQuit(staff);

        ops.restoreFails = false;
        core.handlePlayerJoin(staff);

        assertTrue(ops.restored.contains(staff));
        assertFalse(ops.holdsBelongings(staff));
    }

    @Test
    void quitRestoresBelongingsAfterEagerExitClearedTheFlag() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.scoreboardRemovalFails = true;
        ops.restoreFails = true;
        core.exitStaffMode(staff);

        ops.restoreFails = false;
        core.handlePlayerQuit(staff);

        assertTrue(ops.restored.contains(staff));
        assertFalse(ops.holdsBelongings(staff));
    }

    @Test
    void shutdownRestoresCustodyHolderThatIsNoLongerFlagged() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.restoreFails = true;
        core.exitStaffMode(staff);
        ops.restoreFails = false;

        core.shutdown(false);

        assertTrue(ops.restored.contains(staff));
    }

    @Test
    void enterDoesNotClearInventoryWhenSnapshotCannotBeTaken() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.saveFails = true;

        core.enterStaffMode(staff);

        assertTrue(ops.clearedInventories.isEmpty());
        assertFalse(core.isInStaffMode(staff));
    }

    @Test
    void aRefusedStaffModeTellsTheStaffMember() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.saveFails = true;

        core.enterStaffMode(staff);

        assertEquals(Arrays.asList(localeManager.text("staff_mode.custody.not_saved").legacyText()), ops.messages.get(staff));
        assertNotEquals("staff_mode.custody.not_saved", ops.messages.get(staff).get(0));
    }

    @Test
    void aRefusedStaffModeIsReportedToTheCoreOnce() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.saveFails = true;

        core.enterStaffMode(staff);

        assertEquals(1, refusalsReported(staff));
        assertEquals(1, ops.messages.get(staff).size());
        assertFalse(core.hasUnreportedRefusal(staff));
        assertFalse(core.sessionPlayers().contains(staff));
    }

    @Test
    void aReportedRefusalLeavesNothingToTurnOffSoTheNextTryStartsStaffMode() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.saveFails = true;

        core.enterStaffMode(staff);
        assertFalse(core.isInStaffMode(staff));
        assertFalse(ops.holdsBelongings(staff));

        ops.saveFails = false;
        core.enterStaffMode(staff);

        assertTrue(core.hasStaffInventory(staff));
        assertEquals(1, refusalsReported(staff));
        assertEquals(1, ops.messages.get(staff).size());
    }

    @Test
    void anUnansweredRefusalIsReportedAgainInsteadOfRetryingStaffMode() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.saveFails = true;
        actions.outcome = MemberActionOutcome.NO_CORE;

        core.enterStaffMode(staff);
        ops.saveFails = false;
        core.enterStaffMode(staff);

        assertEquals(2, refusalsReported(staff));
        assertFalse(core.isInStaffMode(staff));
        assertTrue(core.hasUnreportedRefusal(staff));
        assertTrue(core.sessionPlayers().contains(staff));

        actions.outcome = MemberActionOutcome.ACCEPTED;
        core.exitStaffMode(staff);
        assertFalse(core.hasUnreportedRefusal(staff));
        assertEquals(2, refusalsReported(staff));
    }

    @Test
    void aRefusalIsForgottenWhenTheStaffMemberLeaves() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.saveFails = true;
        actions.outcome = MemberActionOutcome.NO_CORE;

        core.enterStaffMode(staff);
        core.handlePlayerQuit(staff);

        assertFalse(core.hasUnreportedRefusal(staff));
    }

    @Test
    void aFailedSetupHidesVanishedStaffAgain() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID hidden = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(hidden, "Hidden");
        core.applyVanish(hidden, true);
        ops.visibilityChangeThreads.clear();
        ops.hotbarFails = true;

        core.enterStaffMode(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(ops.restored.contains(staff));
        List<String> changes = ops.visibilityChangeThreads;
        assertEquals("show " + staff + "<-" + hidden + " on " + hidden, changes.get(0));
        assertEquals("hide " + staff + "<-" + hidden + " on " + hidden, changes.get(changes.size() - 1));
    }

    @Test
    void aFailedSetupIsReportedToTheCoreAndTheStaffMemberOnce() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.hotbarFails = true;

        core.enterStaffMode(staff);

        assertTrue(ops.restored.contains(staff));
        assertEquals(1, refusalsReported(staff));
        assertEquals(Arrays.asList(localeManager.text("staff_mode.setup_failed").legacyText()), ops.messages.get(staff));
        assertNotEquals("staff_mode.setup_failed", ops.messages.get(staff).get(0));
    }

    @Test
    void belongingsThatCannotBeReturnedAfterAFailedSetupStayInCustody() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.hotbarFails = true;
        ops.restoreFails = true;

        core.enterStaffMode(staff);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(core.isRestricted(staff));
        assertFalse(custodyStore.records.get(staff).isReleased());

        ops.restoreFails = false;
        core.handlePlayerQuit(staff);

        assertEquals(Arrays.asList(staff), ops.restored);
        assertTrue(custodyStore.records.get(staff).isReleased());
    }

    @Test
    void aStaffMemberWhoseStaffModeIsRefusedAsTheyJoinDoesNotSeeVanishedStaff() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID hidden = UUID.randomUUID();
        ops.connect(hidden, "Hidden");
        core.applyVanish(hidden, true);
        core.enterStaffMode(staff);
        ops.connect(staff, "Staffer");
        ops.saveFails = true;
        custodyStore.diskReady = new CompletableFuture<>();

        core.handlePlayerJoin(staff);
        assertFalse(ops.hideCalls.contains(staff + "<-" + hidden));
        custodyStore.diskReady.complete(null);

        assertFalse(core.isInStaffMode(staff));
        assertTrue(ops.hideCalls.contains(staff + "<-" + hidden));
    }

    @ParameterizedTest
    @EnumSource(HotbarAction.class)
    void everyActionDoesSomething(HotbarAction action) throws IOException {
        StaffModeCore core = newCore(config(
                "staff_hotbar:",
                "  0:",
                "    item: \"minecraft:stick\"",
                "    action: \"" + action.configName() + "\"",
                "target_hotbar:",
                "  0:",
                "    item: \"minecraft:stick\"",
                "    action: \"" + action.configName() + "\""));
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");
        core.enterStaffMode(staff);
        core.setTarget(staff, target);
        ops.teleports.clear();

        if (action == HotbarAction.TARGET_SELECTOR) core.handleTargetSelect(staff, 0, target);
        else core.handleHotbarAction(staff, 0);

        assertEquals(1, actions.sent.size() + ops.teleports.size() + ops.openedInventories.size());
    }

    private long refusalsReported(UUID staff) {
        return actions.sent.stream()
                .filter(action -> action.getKind() == MemberActionKind.STAFF_MODE_REFUSED && staff.equals(action.getActor()))
                .count();
    }

    @Test
    void nothingIsClearedOrTeleportedWhileTheBelongingsAreBeingWritten() throws IOException {
        CompletableFuture<Void> write = new CompletableFuture<>();
        StaffModeCore core = coreWritingThrough(write);
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");

        core.enterStaffMode(staff);
        core.setTarget(staff, target);
        core.applyVanish(staff, true);
        core.handleHotbarAction(staff, 8);

        assertTrue(ops.clearedInventories.isEmpty());
        assertTrue(ops.gameModes.isEmpty());
        assertTrue(ops.teleports.isEmpty());
        assertTrue(actions.sent.isEmpty());

        write.complete(null);

        assertTrue(core.hasStaffInventory(staff));
        assertEquals(1, ops.teleports.size());
    }

    @Test
    void shutdownWithAFailedReturnKeepsTheCustodyForTheNextJoin() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore beforeRestart = newCore(config);
        UUID staff = staffInStaffModeAwayFromBase(beforeRestart);
        ops.restoreFails = true;
        beforeRestart.shutdown(false);
        assertFalse(custodyStore.records.get(staff).isReleased());
        ops.online.remove(staff);
        ops.restoreFails = false;

        StaffModeCore afterRestart = newCore(config);
        ops.online.add(staff);
        afterRestart.handlePlayerJoin(staff);

        assertTrue(ops.restored.contains(staff));
        assertEquals(Arrays.asList("base"), ops.returnedToStart);
    }

    private StaffModeCore coreWritingThrough(CompletableFuture<Void> write) throws IOException {
        CustodyStore slowStore = new CustodyStore() {
            @Override
            public CompletableFuture<Optional<CustodyRecord>> load(UUID player) {
                return custodyStore.load(player);
            }

            @Override
            public CompletableFuture<Void> save(UUID player, CustodyRecord record) {
                return write;
            }

            @Override
            public CompletableFuture<Void> remove(UUID player) {
                return custodyStore.remove(player);
            }

            @Override
            public CompletableFuture<String> setAside(UUID player) {
                return custodyStore.setAside(player);
            }

            @Override
            public String describe(UUID player) {
                return custodyStore.describe(player);
            }

            @Override
            public void close() {
            }
        };
        StaffModeCore core = new StaffModeCore(config(), localeManager, logger, scheduler,
                new FreezeCore(localeManager, new NoOpFreezeOps()), ops, ops,
                new StaffModePersistence(store, slowStore), actions, () -> "Lobby");
        core.start();
        return core;
    }

    @Test
    void offlineExitLeavesStaffModeAndKeepsVanishSeparate() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        core.applyVanish(staff, true);
        core.setTarget(staff, target);
        ops.online.remove(staff);

        core.exitStaffMode(staff);

        assertFalse(core.isInStaffMode(staff));
        assertNull(core.targetOf(staff));
        assertTrue(core.isVanished(staff));
    }

    @Test
    void shutdownReportsBelongingsItCouldNotReturn() throws IOException {
        StaffModeConfig config = config();
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.restoreFails = true;
        core.handlePlayerQuit(staff);
        ops.restoreFails = false;
        ops.online.remove(staff);

        core.shutdown(false);

        assertFalse(ops.restored.contains(staff));
        assertEquals(1, logger.severe.size());
        assertTrue(logger.severe.get(0).contains(staff.toString()));
    }

    @Test
    void scoreboardResolvesPlaceholders() throws IOException {
        StaffModeConfig config = config(
                "staff_scoreboard:",
                "  enabled: true",
                "  title: \"&bStaff {server}\"",
                "  lines:",
                "    - \"Players: {online}\"",
                "    - \"Me: {player_name}\""
        );
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");

        core.enterStaffMode(staff);

        ScoreboardContent content = ops.scoreboards.get(staff);
        assertNotNull(content);
        assertTrue(content.getTitle().plainText().contains("Lobby"));
        assertEquals("Players: 1", content.getLines().get(0).getText().plainText());
        assertEquals("Me: Staffer", content.getLines().get(1).getText().plainText());
        assertEquals(2, content.getLines().get(0).getScore());
        assertEquals(1, content.getLines().get(1).getScore());
    }

    @Test
    void reloadedStaffScoreboardSettingHidesAndShowsTheShownBoard() throws IOException {
        StaffModeConfig config = config(scoreboards(true, true));
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        assertNotNull(ops.scoreboards.get(staff));

        reload(config, scoreboards(false, true));
        scheduler.runTimers();
        assertNull(ops.scoreboards.get(staff));

        reload(config, scoreboards(true, true));
        scheduler.runTimers();
        assertEquals("Staff board", ops.scoreboards.get(staff).getTitle().plainText());
    }

    @Test
    void reloadedTargetScoreboardSettingHidesAndShowsTheShownBoard() throws IOException {
        StaffModeConfig config = config(scoreboards(true, true));
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");
        core.enterStaffMode(staff);
        core.setTarget(staff, target);
        assertEquals("Target board", ops.scoreboards.get(staff).getTitle().plainText());

        reload(config, scoreboards(true, false));
        scheduler.runTimers();
        assertNull(ops.scoreboards.get(staff));

        reload(config, scoreboards(true, true));
        scheduler.runTimers();
        assertEquals("Target board", ops.scoreboards.get(staff).getTitle().plainText());
    }

    @Test
    void scoreboardTickShowsNoBoardOutsideStaffMode() throws IOException {
        StaffModeConfig config = config(scoreboards(true, true));
        StaffModeCore core = newCore(config);
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        core.exitStaffMode(staff);

        scheduler.runTimers();

        assertNull(ops.scoreboards.get(staff));
    }

    @Test
    void belongingsOfAStaffMemberWhoLeftStaffModeWhileDeadReturnOnceTheyAreAlive() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.dead.add(staff);
        core.handlePlayerDeath(staff);
        core.exitStaffMode(staff);

        scheduler.runTimers();
        assertTrue(ops.restored.isEmpty());

        ops.dead.remove(staff);
        scheduler.runTimers();
        scheduler.runTimers();

        assertEquals(Arrays.asList(staff), ops.restored);
    }

    @Test
    void staffModeEnteredOnTheDeathScreenStartsOnceThePlayerIsAlive() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.dead.add(staff);
        core.handlePlayerDeath(staff);
        core.enterStaffMode(staff);
        assertFalse(ops.holdsBelongings(staff));

        ops.dead.remove(staff);
        scheduler.runTimers();

        assertTrue(core.hasStaffInventory(staff));
    }

    @Test
    void theTimerDoesNotRepeatWhatTheRespawnEventDid() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.dead.add(staff);
        core.handlePlayerDeath(staff);
        int beforeTheRespawn = ops.gameModes.size();

        ops.dead.remove(staff);
        core.handlePlayerRespawn(staff);
        assertEquals(beforeTheRespawn + 1, ops.gameModes.size());

        scheduler.runTimers();
        assertEquals(beforeTheRespawn + 1, ops.gameModes.size());
    }

    @Test
    void aQuitOnTheDeathScreenEndsTheWaitForTheRespawn() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        ops.dead.add(staff);
        core.handlePlayerDeath(staff);
        core.handlePlayerQuit(staff);
        ops.online.remove(staff);

        ops.dead.remove(staff);
        ops.connect(staff, "Staffer");
        core.handlePlayerJoin(staff);
        core.enterStaffMode(staff);
        assertTrue(core.hasStaffInventory(staff));
        int afterTheEntry = ops.gameModes.size();
        scheduler.runTimers();

        assertEquals(afterTheEntry, ops.gameModes.size());
    }

    @Test
    void hotbarFreezeTargetGoesToTheSenderWithoutLocalFeedback() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");
        core.enterStaffMode(staff);
        core.setTarget(staff, target);

        core.handleHotbarAction(staff, 0);

        assertEquals(1, actions.sent.size());
        assertEquals(MemberActionKind.TOGGLE_FREEZE_TARGET, actions.sent.get(0).getKind());
        assertEquals(staff, actions.sent.get(0).getActor());
        assertFalse(ops.messages.containsKey(staff));
    }

    @Test
    void hotbarVanishToggleGoesToTheSenderAndDoesNotVanishLocally() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);

        core.handleHotbarAction(staff, 3);

        assertEquals(MemberActionKind.TOGGLE_VANISH, actions.sent.get(0).getKind());
        assertFalse(core.isVanished(staff));
    }

    @Test
    void hotbarStaffMenuAndStopTargetGoToTheSender() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);

        core.handleHotbarAction(staff, 8);
        core.setTarget(staff, UUID.randomUUID());
        core.handleHotbarAction(staff, 3);

        assertEquals(MemberActionKind.OPEN_STAFF_MENU, actions.sent.get(0).getKind());
        assertEquals(MemberActionKind.CLEAR_TARGET, actions.sent.get(1).getKind());
        assertNotNull(core.targetOf(staff));
    }

    @Test
    void targetSelectSendsTheClickedPlayerAndLeavesTheTargetToTheCore() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID clicked = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(clicked, "Suspect");
        core.enterStaffMode(staff);

        core.handleTargetSelect(staff, 0, clicked);

        assertEquals(MemberActionKind.SELECT_TARGET, actions.sent.get(0).getKind());
        assertEquals(clicked, actions.sent.get(0).getTarget());
        assertNull(core.targetOf(staff));
    }

    @Test
    void anUnreachableCoreTellsTheActorTheNetworkIsUnavailable() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);
        String unavailable = localeManager.text("network.unavailable").legacyText();

        actions.outcome = MemberActionOutcome.NO_CORE;
        core.handleHotbarAction(staff, 8);
        actions.outcome = MemberActionOutcome.RATE_LIMITED;
        core.handleHotbarAction(staff, 8);

        assertEquals(Arrays.asList(unavailable, unavailable), ops.messages.get(staff));
    }

    @Test
    void outcomesTheCoreAlreadyExplainedPrintNothingLocally() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        core.enterStaffMode(staff);

        for (MemberActionOutcome outcome : Arrays.asList(MemberActionOutcome.ACCEPTED, MemberActionOutcome.DENIED,
                MemberActionOutcome.INVALID, MemberActionOutcome.NOT_PERMITTED)) {
            actions.outcome = outcome;
            core.handleHotbarAction(staff, 8);
        }

        assertFalse(ops.messages.containsKey(staff));
    }

    @Test
    void openInventoryStaysLocal() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");
        core.enterStaffMode(staff);
        core.setTarget(staff, target);

        core.handleHotbarAction(staff, 5);

        assertTrue(actions.sent.isEmpty());
        assertEquals(1, ops.openedInventories.size());
    }

    @Test
    void aQuittingTargetDoesNotClearOtherStaffTargets() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");
        core.enterStaffMode(staff);
        core.setTarget(staff, target);

        core.handlePlayerQuit(target);

        assertEquals(target, core.targetOf(staff));
    }

    @Test
    void settingTheSameTargetAgainDoesNotTeleportAgain() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(target, "Target");
        core.enterStaffMode(staff);

        core.setTarget(staff, target);
        core.setTarget(staff, target);

        assertEquals(1, ops.teleports.size());
    }

    @Test
    void sessionPlayersCoverStaffModeVanishAndTargets() throws IOException {
        StaffModeCore core = newCore(config());
        UUID staff = UUID.randomUUID();
        UUID vanished = UUID.randomUUID();
        ops.connect(staff, "Staffer");
        ops.connect(vanished, "Hidden");
        core.enterStaffMode(staff);
        core.applyVanish(vanished, true);

        assertEquals(new HashSet<>(Arrays.asList(staff, vanished)), core.sessionPlayers());
    }

    private StaffModeConfig config() throws IOException {
        return config(
                "staff_hotbar:",
                "  0:",
                "    item: \"minecraft:lead\"",
                "    action: \"target_selector\"",
                "  3:",
                "    item: \"minecraft:lime_dye\"",
                "    action: \"vanish_toggle\"",
                "    toggle_item: \"minecraft:gray_dye\"",
                "  8:",
                "    item: \"minecraft:compass\"",
                "    action: \"staff_menu\"",
                "target_hotbar:",
                "  0:",
                "    item: \"minecraft:ice\"",
                "    action: \"freeze_target\"",
                "  3:",
                "    item: \"minecraft:nether_star\"",
                "    action: \"stop_target\"",
                "  4:",
                "    item: \"minecraft:book\"",
                "    action: \"inspect_target\"",
                "  5:",
                "    item: \"minecraft:chest\"",
                "    action: \"open_inventory\"",
                "  7:",
                "    item: \"minecraft:lime_dye\"",
                "    action: \"vanish_toggle\"",
                "    toggle_item: \"minecraft:gray_dye\"",
                "staff_scoreboard:",
                "  enabled: false",
                "target_scoreboard:",
                "  enabled: false"
        );
    }

    private StaffModeConfig config(String... lines) throws IOException {
        writeConfigFile(lines);
        return StaffModeConfig.load(tempDir, logger);
    }

    private void reload(StaffModeConfig config, String... lines) throws IOException {
        writeConfigFile(lines);
        config.use(StaffModeConfig.readSnapshot(tempDir));
    }

    private void writeConfigFile(String... lines) throws IOException {
        Files.write(tempDir.resolve("staff_mode.yml"),
                String.join(System.lineSeparator(), lines).getBytes(StandardCharsets.UTF_8));
    }

    private static String[] scoreboards(boolean staffEnabled, boolean targetEnabled) {
        return new String[] {
                "staff_scoreboard:",
                "  enabled: " + staffEnabled,
                "  title: \"Staff board\"",
                "  lines:",
                "    - \"{player_name}\"",
                "target_scoreboard:",
                "  enabled: " + targetEnabled,
                "  title: \"Target board\"",
                "  lines:",
                "    - \"{target_name}\""
        };
    }

    private static final class RecordingPluginLogger implements PluginLogger {
        private final List<String> severe = new ArrayList<>();

        @Override
        public void info(String message) {
        }

        @Override
        public void warning(String message) {
        }

        @Override
        public void severe(String message) {
            severe.add(message);
        }
    }

    private static final class NoOpFreezeOps implements FreezeOps {
        @Override
        public void sendMessage(UUID uuid, ChatText message) {
        }

        @Override
        public void onFrozen(UUID target) {
        }

        @Override
        public void onUnfrozen(UUID target) {
        }
    }

    private static final class RecordingActionSender implements MemberActionSender {
        private final List<MemberAction> sent = new ArrayList<>();
        private MemberActionOutcome outcome = MemberActionOutcome.ACCEPTED;

        @Override
        public void send(MemberAction action, Consumer<MemberActionOutcome> onResult) {
            sent.add(action);
            onResult.accept(outcome);
        }
    }
}
