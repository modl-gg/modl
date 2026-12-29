package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.update.TestReleases;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStage;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static gg.modl.minecraft.core.selfupdate.ServerFolder.NEXT_LINE;
import static gg.modl.minecraft.core.selfupdate.ServerFolder.OLD;
import static gg.modl.minecraft.core.selfupdate.ServerFolder.PATCH;
import static gg.modl.minecraft.core.selfupdate.ServerFolder.await;
import static gg.modl.minecraft.core.selfupdate.ServerFolder.install;
import static gg.modl.minecraft.core.selfupdate.ServerFolder.jarOf;
import static gg.modl.minecraft.core.selfupdate.ServerFolder.prepare;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SelfUpdateAgentTest {
    private static final StartupFailure BROKEN = StartupFailure.of("The locale is unreadable.", "Restart the server.");
    private static final ReleaseVersion NEXT_LINE_PATCH = ReleaseVersion.parse("3.1.1");
    private static final ReleaseVersion LATER_LINE = ReleaseVersion.parse("3.2.0");

    @TempDir
    Path root;

    private ServerFolder server;
    private final List<SelfUpdateAgent> agents = new ArrayList<>();

    @BeforeEach
    void createTheServer() throws IOException {
        server = new ServerFolder(root);
    }

    @AfterEach
    void stopEverything() {
        agents.forEach(SelfUpdateAgent::shutdown);
        server.close();
    }

    @Test
    void aProxySwapsTheFileWhenItStopsAndConfirmsItOnceTheNewVersionConnected() throws IOException {
        server.published(PATCH);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
        assertArrayEquals(jarOf(OLD), server.installedJar());
        assertEquals(1, count(server.logger.infos(), "modl 3.0.1 is ready. Restart this server to finish the update."));
        old.shutdown();

        assertArrayEquals(jarOf(PATCH), server.installedJar());
        SelfUpdateAgent updated = start(PATCH);
        updated.answered(install(PATCH));
        updated.connected();
        awaitLine(server.logger.infos(), "This server now runs modl 3.0.1 (before: 3.0.0).");
        await("the update to be accepted", () -> record().accepted() != null);
        assertNull(record().current());
        assertFalse(Files.exists(server.files.versionDirectory(OLD)));
        assertFalse(Files.exists(server.files.versionDirectory(PATCH)));
        assertEquals(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, PATCH), updated.report());
    }

    @Test
    void aBukkitServerGetsTheFileInItsUpdateFolderUnderTheNameItAlreadyHas() throws IOException {
        server.withUpdateFolder().published(PATCH);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);

        assertArrayEquals(jarOf(PATCH), Files.readAllBytes(server.updateFolder.resolve(ServerFolder.JAR_NAME)));
        assertArrayEquals(jarOf(OLD), server.installedJar());
        old.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());
        assertTrue(Files.exists(server.updateFolder.resolve(ServerFolder.JAR_NAME)));
    }

    @Test
    void aReloadLeavesTheRunningVersionInPlace() throws IOException {
        server.withUpdateFolder().published(PATCH);
        SelfUpdateAgent old = start(OLD);
        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);

        server.site().reloads();
        old.shutdown();

        assertFalse(Files.exists(server.updateFolder.resolve(ServerFolder.JAR_NAME)));
        assertEquals(PluginUpdateStage.STAGED, server.record().current().stage());
        SelfUpdateAgent reloaded = start(OLD);
        reloaded.answered(install(PATCH));
        awaitReport(reloaded, PluginUpdateStatus.RESTART, PATCH);
        assertEquals(1, server.downloads(PATCH));
        assertTrue(Files.exists(server.updateFolder.resolve(ServerFolder.JAR_NAME)));
    }

    @Test
    void aPreparedVersionIsNotInstalledBeforeThePanelSaysSo() throws IOException {
        server.published(NEXT_LINE);
        SelfUpdateAgent old = start(OLD);

        old.answered(prepare(NEXT_LINE));
        awaitReport(old, PluginUpdateStatus.READY, NEXT_LINE);
        assertTrue(server.logger.infos().isEmpty(), server.logger.infos().toString());
        old.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());

        SelfUpdateAgent restarted = start(OLD);
        restarted.answered(prepare(NEXT_LINE));
        awaitReport(restarted, PluginUpdateStatus.READY, NEXT_LINE);
        restarted.answered(install(NEXT_LINE));
        awaitReport(restarted, PluginUpdateStatus.RESTART, NEXT_LINE);
        restarted.shutdown();
        assertArrayEquals(jarOf(NEXT_LINE), server.installedJar());
        assertEquals(1, server.downloads(NEXT_LINE));
    }

    @Test
    void aWithdrawnPreparationRemovesWhatWasDownloaded() throws IOException {
        server.withUpdateFolder().published(NEXT_LINE);
        SelfUpdateAgent old = start(OLD);
        old.answered(install(NEXT_LINE));
        awaitReport(old, PluginUpdateStatus.RESTART, NEXT_LINE);

        old.answered(install(OLD));
        awaitReport(old, PluginUpdateStatus.CURRENT, OLD);

        assertFalse(Files.exists(server.updateFolder.resolve(ServerFolder.JAR_NAME)));
        assertFalse(Files.exists(server.files.versionDirectory(NEXT_LINE)));
        assertNull(server.record().current());
    }

    @Test
    void updatesTurnedOffDownloadNothing() {
        server.updatesTurnedOff().published(PATCH);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.TURNED_OFF);
        assertEquals(0, server.mirror.totalRequests());
    }

    @Test
    void aBuildWithoutReleaseKeysInstallsNothing() {
        server.builtWithoutReleaseKeys().published(PATCH);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.UNSIGNED_BUILD);
        assertEquals(0, server.mirror.totalRequests());
    }

    @Test
    void aReleaseSomeoneElseSignedIsRefusedBeforeItsFileIsDownloaded() {
        server.published(PATCH, jarOf(PATCH), TestReleases.create());
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.RELEASE_REJECTED);
        assertEquals(0, server.downloads(PATCH));
        old.shutdown();
        assertUntouched();
    }

    @Test
    void aFileThatIsNotTheSignedOneIsNeverInstalled() {
        server.published(PATCH);
        byte[] forged = jarOf(PATCH);
        forged[forged.length - 1] ^= 1;
        server.replacePublishedJar(PATCH, forged);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.RELEASE_REJECTED);
        old.shutdown();
        assertUntouched();
    }

    @Test
    void aReleaseFileOfAnotherVersionIsRefused() {
        server.published(PATCH);
        server.mirror.publish(NEXT_LINE.toString(), SignedRelease.ENVELOPE_FILE,
                server.signer().envelope(TestReleases.manifest(PATCH.toString())));
        SelfUpdateAgent old = start(OLD);

        old.answered(install(NEXT_LINE));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.RELEASE_REJECTED);
    }

    @Test
    void aServerThatLacksWhatTheVersionNeedsKeepsItsVersionAndSaysWhy() {
        server.published(PATCH, jarOf(PATCH, ServerFolder.REQUIREMENTS + "needs SPIGOT packetevents 2.16.0\n"), server.signer());
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.REQUIREMENT_UNMET);
        assertEquals(new UnmetRequirement("packetevents", "2.16.0", "2.15.1"), old.report().requirement());
        awaitLine(server.logger.warnings(), "modl 3.0.1 cannot be installed on this server: it needs PacketEvents 2.16.0 or newer, and"
                + " this server has 2.15.1.");
        old.shutdown();
        assertUntouched();
    }

    @Test
    void aRequirementThisVersionDoesNotKnowKeepsTheServerOnItsVersion() {
        server.published(PATCH, jarOf(PATCH, ServerFolder.REQUIREMENTS + "needs SPIGOT glibc 2.40\n"), server.signer());
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.REQUIREMENT_UNKNOWN);
    }

    @Test
    void aVersionThatNoLongerSupportsThisServerIsNotInstalled() {
        server.published(PATCH, jarOf(PATCH, "modl-plugin-requirements 1\nneeds VELOCITY java 17\n"), server.signer());
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.SERVER_UNSUPPORTED);
    }

    @Test
    void failedDownloadsWarnOnlyFromTheThirdOnAndATryLaterSucceeds() {
        SelfUpdateAgent old = start(OLD);

        for (int attempt = 0; attempt < 4; attempt++) {
            int failed = attempt + 1;
            old.answered(install(PATCH, attempt));
            await("download " + failed, () -> server.mirror.requests(PATCH.toString(), SignedRelease.ENVELOPE_FILE) == failed);
            awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.DOWNLOAD_FAILED);
        }
        await("the warning", () -> server.logger.warnings().size() == 1);
        assertEquals(2, server.logger.debugs().stream().filter(line -> line.startsWith("modl 3.0.1 cannot be installed")).count());

        server.published(PATCH);
        old.answered(install(PATCH, 4));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
    }

    @Test
    void aVersionThatDoesNotStartGivesWayToTheOneBeforeUntilItIsTriedAgain() throws IOException {
        updateTo(PATCH);
        SelfUpdateAgent broken = start(PATCH);

        broken.startFailed(BROKEN);
        awaitReport(broken, PluginUpdateStatus.RESTART, OLD);
        awaitLine(server.logger.warnings(), "modl 3.0.1 did not start (The locale is unreadable). Restart this server to return to modl"
                + " 3.0.0.");
        broken.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());

        SelfUpdateAgent back = start(OLD);
        awaitLine(server.logger.warnings(), "modl 3.0.1 did not start on this server, so modl 3.0.0 is back. Reason: The locale is"
                + " unreadable.");
        back.answered(install(PATCH));
        awaitProblem(back, PluginUpdateStatus.FAILED, PluginUpdateProblem.START_FAILED);
        back.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());

        SelfUpdateAgent retried = start(OLD);
        retried.answered(install(PATCH, 1));
        awaitReport(retried, PluginUpdateStatus.RESTART, PATCH);
    }

    @Test
    void aFailureTheHostCausedKeepsTheNewVersion() throws IOException {
        updateTo(PATCH);
        for (int restart = 0; restart < PluginUpdate.MAX_STARTS + 2; restart++) {
            SelfUpdateAgent updated = agent(PATCH);
            assertEquals(Optional.empty(), updated.begin());
            updated.startFailed(BROKEN.blamingTheHost());
            updated.shutdown();
        }

        assertArrayEquals(jarOf(PATCH), server.installedJar());
        assertEquals(PluginUpdateStage.STARTED, server.record().current().stage());
    }

    @Test
    void aVersionThatKeepsStoppingStartsWhenTheOneBeforeCannotBePutBack() throws IOException {
        updateTo(PATCH);
        for (int crash = 0; crash < PluginUpdate.MAX_STARTS; crash++) {
            agent(PATCH).begin();
            server.crash();
        }
        Path second = Files.write(server.plugins.resolve("modl-2.jar"), jarOf(OLD));

        SelfUpdateAgent stuck = agent(PATCH);
        assertEquals(Optional.empty(), stuck.begin());
        assertEquals(PluginUpdateStatus.FAILED, stuck.report().status());
        assertArrayEquals(jarOf(PATCH), server.installedJar());

        Files.delete(second);
        stuck.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());
    }

    @Test
    void aBukkitServerThatCannotGiveTheOldFileBackTriesAgainWhenItStops() throws IOException {
        server.withUpdateFolder();
        server.published(PATCH);
        SelfUpdateAgent old = start(OLD);
        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
        old.shutdown();
        server.applyUpdateFolder();
        Path chosen = Files.write(server.updateFolder.resolve(ServerFolder.JAR_NAME), jarOf(NEXT_LINE));
        SelfUpdateAgent broken = start(PATCH);
        broken.startFailed(BROKEN);
        awaitProblem(broken, PluginUpdateStatus.FAILED, PluginUpdateProblem.START_FAILED);

        broken.answered(install(PATCH));
        Files.delete(chosen);
        broken.shutdown();
        assertEquals(PluginUpdateStatus.FAILED, broken.report().status());
        server.applyUpdateFolder();

        assertArrayEquals(jarOf(OLD), server.installedJar());
    }

    @Test
    void aRecordThatCannotBeReadForAMomentIsNotLost() throws IOException {
        updateTo(PATCH);
        SelfUpdateAgent broken = start(PATCH);
        File record = server.files.pluginUpdateFile().toFile();
        assumeTrue(record.setReadable(false) && !Files.isReadable(record.toPath()));
        try {
            broken.startFailed(BROKEN);
            awaitReport(broken, PluginUpdateStatus.RESTART, OLD);
        } finally {
            assertTrue(record.setReadable(true));
        }
        broken.shutdown();

        assertEquals(PluginUpdateStage.RETURNING, stage());
        assertArrayEquals(jarOf(OLD), server.installedJar());
    }

    @Test
    void aRefusedServerDoesNotDownloadAgainAtEveryRetry() throws Exception {
        SelfUpdateAgent old = start(OLD);
        old.refused(VersionCompatibility.PLUGIN_OLDER);
        old.answered(install(PATCH));
        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.DOWNLOAD_FAILED);
        int requests = server.mirror.totalRequests();
        CountDownLatch changed = new CountDownLatch(1);
        old.onReportChanged(changed::countDown);

        old.refused(VersionCompatibility.PLUGIN_OLDER);

        assertFalse(changed.await(300, TimeUnit.MILLISECONDS));
        assertEquals(requests, server.mirror.totalRequests());
    }

    @Test
    void aServerThatDiesThreeTimesDuringItsStartReturnsOnTheNextOne() throws IOException {
        updateTo(PATCH);
        for (int crash = 0; crash < 3; crash++) {
            assertEquals(Optional.empty(), agent(PATCH).begin());
            server.crash();
        }

        Optional<StartupFailure> returning = agent(PATCH).begin();

        assertTrue(returning.isPresent());
        assertEquals("modl 3.0.1 stopped 3 times before it was ready.", returning.get().getReason());
        assertEquals("Restart this server to return to modl 3.0.0.", returning.get().getRemedy());
        assertArrayEquals(jarOf(OLD), server.installedJar());
    }

    @Test
    void restartsWhileThePanelIsAwayAreNotFailedStarts() throws IOException {
        updateTo(PATCH);

        for (int restart = 0; restart < 6; restart++) {
            SelfUpdateAgent updated = start(PATCH);
            updated.unreachable();
            await("the start to be recorded", () -> stage() == PluginUpdateStage.STARTED);
            updated.shutdown();
        }

        assertArrayEquals(jarOf(PATCH), server.installedJar());
    }

    @Test
    void anOldFileSomethingPutBackIsNotReplacedAgainUntilTheOwnerTriesAgain() throws IOException {
        updateTo(PATCH);
        start(PATCH).shutdown();
        Files.write(server.jar, jarOf(OLD));

        SelfUpdateAgent putBack = start(OLD);

        awaitLine(server.logger.warnings(), "modl 3.0.0 was put back on this server, so modl 3.0.1 is not installed again until you press"
                + " Try again in Panel > Settings > System > Updates.");
        putBack.answered(install(PATCH));
        awaitProblem(putBack, PluginUpdateStatus.FAILED, PluginUpdateProblem.JAR_PUT_BACK);
        putBack.answered(install(PATCH, 1));
        awaitReport(putBack, PluginUpdateStatus.RESTART, PATCH);
    }

    @Test
    void aCancelledLineReturnsAndComesBackWhenThePanelWantsItAgain() throws IOException {
        updateTo(NEXT_LINE);
        SelfUpdateAgent updated = start(NEXT_LINE);
        updated.answered(install(NEXT_LINE));
        updated.refused(VersionCompatibility.SERVER_OLDER);
        await("the start to be recorded", () -> stage() == PluginUpdateStage.STARTED);
        assertEquals(Optional.of("The modl server is updated next. modl reconnects on its own afterwards."),
                updated.remedyFor(VersionCompatibility.SERVER_OLDER));

        updated.answered(install(OLD));
        awaitReport(updated, PluginUpdateStatus.RESTART, OLD);
        awaitLine(server.logger.warnings(), "The update to modl 3.1.0 was cancelled. Restart this server to return to modl 3.0.0.");
        assertEquals(Optional.of("Restart this server to return to modl 3.0.0."), updated.remedyFor(VersionCompatibility.SERVER_OLDER));

        updated.answered(install(NEXT_LINE, 1));
        awaitReport(updated, PluginUpdateStatus.CURRENT, NEXT_LINE);
        updated.shutdown();
        assertArrayEquals(jarOf(NEXT_LINE), server.installedJar());
    }

    @Test
    void aCancelledUpdateIsQuietOnceThePreviousVersionIsBack() throws IOException {
        updateTo(NEXT_LINE);
        SelfUpdateAgent updated = start(NEXT_LINE);
        updated.refused(VersionCompatibility.SERVER_OLDER);
        updated.answered(install(OLD));
        awaitReport(updated, PluginUpdateStatus.RESTART, OLD);
        updated.shutdown();
        int warnings = server.logger.warnings().size();

        SelfUpdateAgent back = start(OLD);
        back.answered(install(OLD));
        back.connected();
        awaitReport(back, PluginUpdateStatus.CURRENT, OLD);

        assertArrayEquals(jarOf(OLD), server.installedJar());
        assertEquals(warnings, server.logger.warnings().size(), server.logger.warnings().toString());
    }

    @Test
    void aFinishedDatabaseUpgradeOfTheBuiltInPanelLeavesNoWayBack() throws IOException {
        updateTo(NEXT_LINE);
        commitThePanelUpgrade();
        SelfUpdateAgent updated = start(NEXT_LINE);

        updated.startFailed(BROKEN);

        awaitProblem(updated, PluginUpdateStatus.FAILED, PluginUpdateProblem.START_FAILED);
        updated.shutdown();
        assertArrayEquals(jarOf(NEXT_LINE), server.installedJar());
        assertTrue(server.logger.warnings().isEmpty(), server.logger.warnings().toString());
    }

    @Test
    void aFileTheOwnerReplacedMeanwhileStays() throws IOException {
        server.published(PATCH);
        SelfUpdateAgent old = start(OLD);
        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);

        byte[] chosen = "chosen by the owner".getBytes(StandardCharsets.UTF_8);
        Files.write(server.jar, chosen);
        old.shutdown();

        assertArrayEquals(chosen, server.installedJar());
    }

    @Test
    void aSecondModlFileBlocksTheUpdate() throws IOException {
        server.published(PATCH);
        Files.write(server.plugins.resolve("modl-2.jar"), jarOf(OLD));
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.JAR_DUPLICATED);
        assertEquals(0, server.mirror.totalRequests());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aLinkedFileBlocksTheUpdate() throws IOException {
        server.published(PATCH);
        Path shared = Files.move(server.jar, root.resolve("shared.jar"));
        Files.createSymbolicLink(server.jar, shared);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.JAR_LINKED);
        assertArrayEquals(jarOf(OLD), Files.readAllBytes(shared));
    }

    @Test
    void aWindowsProxyIsToldToReplaceTheFileByHand() {
        server.onWindows().published(PATCH);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.JAR_LOCKED);
    }

    @Test
    void theBuiltInPanelIsFetchedForANewLineAndMayRefuseIt() {
        RecordingPanel panel = new RecordingPanel();
        server.hosting(panel).published(PATCH).published(NEXT_LINE);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
        assertTrue(panel.prepared.isEmpty());

        old.answered(prepare(NEXT_LINE));
        awaitReport(old, PluginUpdateStatus.READY, NEXT_LINE);
        assertEquals(List.of(NEXT_LINE), panel.prepared);

        panel.refusal = SelfUpdateException.unmet(new UnmetRequirement("java", "25", "21"));
        old.answered(install(NEXT_LINE, 1));
        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.REQUIREMENT_UNMET);
        old.shutdown();
        assertUntouched();
    }

    @Test
    void aRefusedPluginSaysThatItsUpdateIsOnTheWay() {
        server.published(NEXT_LINE);
        SelfUpdateAgent old = start(OLD);

        old.answered(install(NEXT_LINE));
        old.refused(VersionCompatibility.PLUGIN_OLDER);
        awaitReport(old, PluginUpdateStatus.RESTART, NEXT_LINE);

        assertEquals(Optional.of("modl 3.1.0 is ready. Restart this server to finish the update."),
                old.remedyFor(VersionCompatibility.PLUGIN_OLDER));
        assertEquals(Optional.empty(), old.remedyFor(VersionCompatibility.SERVER_OLDER));
    }

    @Test
    void aDamagedRecordIsForgottenAndTheServerStarts() throws IOException {
        server.published(PATCH);
        Files.createDirectories(server.files.root());
        Files.write(server.files.pluginUpdateFile(), "{\"format\":1,\"current\":3}".getBytes(StandardCharsets.UTF_8));

        SelfUpdateAgent old = start(OLD);

        assertFalse(Files.exists(server.files.pluginUpdateFile()));
        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
    }

    @Test
    void everyChangedReportReachesItsListenersUntilTheyLeave() {
        server.published(PATCH);
        SelfUpdateAgent old = start(OLD);
        List<PluginUpdateStatus> seen = new CopyOnWriteArrayList<>();
        Runnable leave = old.onReportChanged(() -> seen.add(old.report().status()));

        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
        await("both reports", () -> seen.size() == 2);
        assertEquals(List.of(PluginUpdateStatus.DOWNLOADING, PluginUpdateStatus.RESTART), seen);

        leave.run();
        old.answered(install(OLD));
        awaitReport(old, PluginUpdateStatus.CURRENT, OLD);
        assertEquals(2, seen.size());
    }

    @Test
    void anotherLineChosenWhileTheOldPanelRefusesReturnsToTheVersionItWorkedWith() throws IOException {
        updateTo(NEXT_LINE);
        server.published(LATER_LINE);
        SelfUpdateAgent updated = start(NEXT_LINE);
        updated.refused(VersionCompatibility.SERVER_OLDER);

        updated.answered(prepare(LATER_LINE));
        awaitReport(updated, PluginUpdateStatus.RESTART, OLD);
        updated.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());

        SelfUpdateAgent back = start(OLD);
        back.answered(install(LATER_LINE));
        awaitReport(back, PluginUpdateStatus.RESTART, LATER_LINE);
    }

    @Test
    void anotherLineIsInstalledDirectlyWhenThePanelLeftNoWayBack() throws IOException {
        updateTo(NEXT_LINE);
        commitThePanelUpgrade();
        server.published(LATER_LINE);
        SelfUpdateAgent updated = start(NEXT_LINE);
        updated.refused(VersionCompatibility.SERVER_OLDER);

        updated.answered(install(LATER_LINE));

        awaitReport(updated, PluginUpdateStatus.RESTART, LATER_LINE);
        assertEquals(NEXT_LINE, record().current().from());
    }

    @Test
    void aPatchOfTheSameLineChosenMeanwhileKeepsTheWayBack() throws IOException {
        updateTo(NEXT_LINE);
        server.published(NEXT_LINE_PATCH);
        SelfUpdateAgent updated = start(NEXT_LINE);
        updated.answered(install(NEXT_LINE_PATCH));
        updated.refused(VersionCompatibility.SERVER_OLDER);
        await("the start to be recorded", () -> stage() == PluginUpdateStage.STARTED);
        assertEquals(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, NEXT_LINE), updated.report());

        updated.answered(install(OLD));
        awaitReport(updated, PluginUpdateStatus.RESTART, OLD);
        updated.shutdown();
        assertArrayEquals(jarOf(OLD), server.installedJar());
    }

    @Test
    void aPatchThePanelHasAlreadyLeftBehindMovesOnToThePanelsLine() throws IOException {
        updateTo(PATCH);
        server.published(NEXT_LINE);
        SelfUpdateAgent updated = start(PATCH);
        updated.refused(VersionCompatibility.PLUGIN_OLDER);

        updated.answered(install(NEXT_LINE));

        awaitReport(updated, PluginUpdateStatus.RESTART, NEXT_LINE);
        assertEquals(PATCH, record().current().from());
    }

    @Test
    void anOldFileTheHostPutsBackAfterTheUpdateIsNotReplacedAtEveryStart() throws IOException {
        server.withUpdateFolder().published(PATCH);
        SelfUpdateAgent old = start(OLD);
        old.answered(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
        old.shutdown();
        server.applyUpdateFolder();
        SelfUpdateAgent updated = start(PATCH);
        updated.connected();
        await("the update to be accepted", () -> record().accepted() != null);
        updated.shutdown();

        Files.write(server.jar, jarOf(OLD));
        SelfUpdateAgent restored = start(OLD);

        awaitLine(server.logger.warnings(), "modl 3.0.0 was put back on this server, so modl 3.0.1 is not installed again until you press"
                + " Try again in Panel > Settings > System > Updates.");
        restored.answered(install(PATCH));
        awaitProblem(restored, PluginUpdateStatus.FAILED, PluginUpdateProblem.JAR_PUT_BACK);
        assertFalse(Files.exists(server.updateFolder.resolve(ServerFolder.JAR_NAME)));
    }

    @Test
    void aKeyTheBuiltInPanelKnowsIsRevokedProvesNothing() throws IOException {
        server.published(PATCH);
        server.panelFiles.recordRevokedKeys(server.signingKeyRevoked());
        SelfUpdateAgent old = start(OLD);

        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.RELEASE_REJECTED);
        assertEquals(0, server.downloads(PATCH));
    }

    @Test
    void aPanelThatFinishesItsUpgradeAfterAllKeepsTheNewVersion() throws IOException {
        updateTo(NEXT_LINE);
        SelfUpdateAgent updated = start(NEXT_LINE);
        updated.startFailed(BROKEN);
        awaitReport(updated, PluginUpdateStatus.RESTART, OLD);

        commitThePanelUpgrade();
        updated.shutdown();

        assertArrayEquals(jarOf(NEXT_LINE), server.installedJar());
        assertEquals(PluginUpdateStage.STARTED, stage());
        awaitLine(server.logger.warnings(), "modl 3.0.0 could not be put back: the data of the panel on this server already belongs to"
                + " modl 3.1.0.");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aStartThatCannotBeWrittenDownStillKnowsItsWayBack() throws IOException {
        updateTo(PATCH);
        whileNothingCanBeWritten(() -> {
            SelfUpdateAgent broken = start(PATCH);
            broken.startFailed(BROKEN);
            awaitReport(broken, PluginUpdateStatus.RESTART, OLD);
            broken.shutdown();
            return broken;
        });

        assertArrayEquals(jarOf(OLD), server.installedJar());
        assertEquals(1, server.logger.warnings().stream().filter(line -> line.startsWith("modl could not write ")).count());
    }

    @Test
    void aRefusalThatCouldNotBeWrittenDownStillHoldsAndIsWrittenLater() throws IOException {
        updateTo(PATCH);
        SelfUpdateAgent broken = start(PATCH);
        broken.startFailed(BROKEN);
        awaitReport(broken, PluginUpdateStatus.RESTART, OLD);
        broken.shutdown();
        int downloads = server.downloads(PATCH);
        SelfUpdateAgent back = whileNothingCanBeWritten(() -> {
            SelfUpdateAgent started = start(OLD);
            started.answered(install(PATCH));
            awaitProblem(started, PluginUpdateStatus.FAILED, PluginUpdateProblem.START_FAILED);
            return started;
        });

        back.connected();

        await("the refusal to be written", () -> record().refused() != null);
        assertEquals(PluginUpdateReport.failed(PATCH, PluginUpdateProblem.START_FAILED), back.report());
        back.shutdown();
        assertUntouched();
        assertEquals(downloads, server.downloads(PATCH));
    }

    @Test
    void anAcceptedUpdateThatCouldNotBeWrittenDownIsWrittenLater() throws IOException {
        updateTo(PATCH);
        SelfUpdateAgent updated = whileNothingCanBeWritten(() -> {
            SelfUpdateAgent started = start(PATCH);
            started.connected();
            started.answered(install(PATCH));
            awaitReport(started, PluginUpdateStatus.CURRENT, PATCH);
            await("the update to be accepted", () -> server.logger.infos().stream().anyMatch(line -> line.contains("3.0.1")));
            return started;
        });
        assertNull(record().accepted());

        updated.connected();

        await("the accepted update to be written", () -> record().accepted() != null);
        assertEquals(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, PATCH), updated.report());
    }

    @Test
    void theRecordOfALaterModlIsLeftAloneAndNothingIsInstalled() throws IOException {
        server.published(PATCH);
        Files.createDirectories(server.files.root());
        byte[] later = "{\"format\":2,\"plan\":[]}".getBytes(StandardCharsets.UTF_8);
        Files.write(server.files.pluginUpdateFile(), later);

        SelfUpdateAgent old = start(OLD);
        old.answered(install(PATCH));

        awaitProblem(old, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.OTHER);
        old.shutdown();
        assertArrayEquals(later, Files.readAllBytes(server.files.pluginUpdateFile()));
        assertEquals(0, server.mirror.totalRequests());
        assertUntouched();
    }

    @Test
    void aFileThatCanNeverBeSwappedIsReportedInsteadOfPromisedAgain() throws IOException {
        server.published(PATCH);
        for (int stop = 1; stop <= PluginUpdate.MAX_PLACEMENTS; stop++) {
            SelfUpdateAgent old = start(OLD);
            old.answered(install(PATCH));
            awaitReport(old, PluginUpdateStatus.RESTART, PATCH);
            Path second = Files.write(server.plugins.resolve("modl-2.jar"), jarOf(OLD));
            old.shutdown();
            Files.delete(second);
        }
        assertUntouched();

        SelfUpdateAgent tired = start(OLD);
        tired.answered(install(PATCH));
        awaitProblem(tired, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.JAR_DUPLICATED);

        tired.answered(install(PATCH, 1));
        awaitReport(tired, PluginUpdateStatus.RESTART, PATCH);
        tired.shutdown();
        assertArrayEquals(jarOf(PATCH), server.installedJar());
    }

    @Test
    void anAnswerThatWasOnItsWayDoesNotReplaceWhatThePanelPushed() {
        server.published(PATCH);
        SelfUpdateAgent old = start(OLD);
        old.pushed(install(PATCH));
        awaitReport(old, PluginUpdateStatus.RESTART, PATCH);

        old.answered(install(OLD));
        assertEquals(PATCH, old.report().version());

        old.linkLost();
        old.answered(install(OLD));
        awaitReport(old, PluginUpdateStatus.CURRENT, OLD);
    }

    @Test
    void aSecondServerInTheSameFolderLeavesTheUpdateToTheFirst() throws IOException {
        server.published(PATCH);
        SelfUpdateAgent first = start(OLD);
        first.answered(install(PATCH));
        awaitReport(first, PluginUpdateStatus.RESTART, PATCH);
        PluginUpdateRecord before = record();

        SelfUpdateAgent second = start(OLD);
        second.answered(install(PATCH));
        awaitProblem(second, PluginUpdateStatus.BLOCKED, PluginUpdateProblem.OTHER);
        second.answered(install(OLD));
        awaitReport(second, PluginUpdateStatus.CURRENT, OLD);
        second.shutdown();

        assertEquals(before, record());
        assertUntouched();
        assertEquals(1, count(server.logger.warnings(), "modl 3.0.1 cannot be installed on this server: another running server uses the"
                + " same modl folder (" + server.files.root() + ")."));
        first.shutdown();
        assertArrayEquals(jarOf(PATCH), server.installedJar());
    }

    private <T> T whileNothingCanBeWritten(Supplier<T> action) {
        File updates = server.files.root().toFile();
        assumeTrue(updates.setWritable(false) && !Files.isWritable(updates.toPath()));
        try {
            return action.get();
        } finally {
            assertTrue(updates.setWritable(true));
        }
    }

    private void commitThePanelUpgrade() throws IOException {
        UpdateTransaction upgrade = UpdateTransaction.builder("upgrade-1", TransactionKind.MANUAL, OLD, NEXT_LINE,
                Instant.parse("2026-12-20T09:00:00Z")).build().migrating(true).starting();
        server.panelFiles.writePending(upgrade);
        assertTrue(server.panelFiles.commitPending(upgrade, Instant.parse("2026-12-20T09:01:00Z")));
    }

    private void updateTo(ReleaseVersion next) throws IOException {
        server.published(next);
        SelfUpdateAgent old = start(OLD);
        old.answered(install(next));
        awaitReport(old, PluginUpdateStatus.RESTART, next);
        old.shutdown();
        assertArrayEquals(jarOf(next), server.installedJar());
        server.logger.warnings().clear();
    }

    private SelfUpdateAgent start(ReleaseVersion running) {
        SelfUpdateAgent started = server.started(running);
        agents.add(started);
        return started;
    }

    private SelfUpdateAgent agent(ReleaseVersion running) {
        SelfUpdateAgent created = server.agent(running);
        agents.add(created);
        return created;
    }

    private PluginUpdateStage stage() {
        return record().current().stage();
    }

    private PluginUpdateRecord record() {
        try {
            return server.record();
        } catch (IOException unreadable) {
            throw new AssertionError(unreadable);
        }
    }


    private void assertUntouched() {
        try {
            assertArrayEquals(jarOf(OLD), server.installedJar());
        } catch (IOException missing) {
            throw new AssertionError(missing);
        }
    }

    private static void awaitReport(SelfUpdateAgent agent, PluginUpdateStatus status, ReleaseVersion version) {
        PluginUpdateReport expected = PluginUpdateReport.of(status, version);
        await(status + " " + version, () -> agent.report().equals(expected));
    }

    private static void awaitProblem(SelfUpdateAgent agent, PluginUpdateStatus status, PluginUpdateProblem problem) {
        await(status + " " + problem, () -> agent.report().status() == status && agent.report().problem() == problem);
    }

    private static void awaitLine(List<String> lines, String expected) {
        await(expected, () -> lines.contains(expected));
    }

    private static long count(List<String> lines, String expected) {
        return lines.stream().filter(expected::equals).count();
    }

    private static final class RecordingPanel implements HostedPanel {
        private final List<ReleaseVersion> prepared = new CopyOnWriteArrayList<>();
        private volatile SelfUpdateException refusal;

        @Override
        public void requireUpdatable(SignedRelease release) throws SelfUpdateException {
            SelfUpdateException refused = refusal;
            if (refused != null) throw refused;
        }

        @Override
        public void prepare(ReleaseVersion version, BooleanSupplier stopping) {
            prepared.add(version);
        }
    }
}
