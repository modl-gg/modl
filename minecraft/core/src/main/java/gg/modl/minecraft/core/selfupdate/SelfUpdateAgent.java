package gg.modl.minecraft.core.selfupdate;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.logging.Logger;
import gg.modl.minecraft.core.boot.PluginHost;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.embedded.DebugLogAdapter;
import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.EmbeddedServerPaths;
import gg.modl.minecraft.core.embedded.ReleaseSource;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.PluginStart;
import gg.modl.update.PluginUpdate;
import gg.modl.update.PluginUpdateFiles;
import gg.modl.update.PluginUpdateProblem;
import gg.modl.update.PluginUpdateRecord;
import gg.modl.update.PluginUpdateReport;
import gg.modl.update.PluginUpdateStage;
import gg.modl.update.PluginUpdateStatus;
import gg.modl.update.PluginUpdateTarget;
import gg.modl.update.RefusedPluginVersion;
import gg.modl.update.ReleaseKeys;
import gg.modl.update.ReleaseTrust;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import gg.modl.update.UpdateFiles;
import gg.modl.update.UpdateStateException;
import gg.modl.update.VersionCompatibility;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

public final class SelfUpdateAgent implements SelfUpdate {
    static final String THREAD_NAME = "modl-self-update";
    static final int QUIET_DOWNLOAD_FAILURES = 2;
    private static final long STOP_WAIT_MILLIS = 3_000;
    private static final long SPARE_BYTES = 32L * 1024 * 1024;
    private static final long[] DOWNLOAD_RETRY_MINUTES = {1, 5, 15, 60};
    private static final long BLOCKED_RETRY_MINUTES = 60;

    private final ReleaseVersion running;
    private final UpdateSite site;
    private final UpdateFiles files;
    private final UpdateJournal journal;
    private final ReleaseJars releases;
    private final KeptJars kept;
    private final WayBack wayBack;
    private final FolderClaim folder;
    private final UpdateTargets targets = new UpdateTargets();
    private final Function<ConnectionConfig, SelfUpdateSettings> configured;
    private final SelfUpdateText text;
    private final boolean windows;
    private final Clock clock;
    private final PluginLogger logger;
    private final ScheduledThreadPoolExecutor worker;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Set<String> announced = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean reconciling = new AtomicBoolean();
    private final Object changes = new Object();

    private volatile PluginUpdateReport report;
    private volatile @Nullable PluginUpdate unconfirmed;
    private volatile @Nullable SelfUpdateSettings settings;
    private volatile HostedPanel panel = HostedPanel.NONE;
    private volatile boolean stopping;
    private @Nullable RunningJar jar;
    private @Nullable JarSwap swap;
    private @Nullable SelfUpdateException jarProblem;
    private @Nullable JarFileToPlace armed;
    private volatile @Nullable SelfUpdateException unavailable;
    private @Nullable VersionCompatibility refusal;
    private int failedDownloads;
    private Runnable cancelRetry = SelfUpdateAgent::nothingScheduled;

    SelfUpdateAgent(ReleaseVersion running, UpdateSite site, UpdateFiles files, UpdateFiles panelFiles, FolderClaim folder,
                    ReleaseKeys keys, ArtifactDownloader downloader, Function<ConnectionConfig, SelfUpdateSettings> configured,
                    boolean proxy, boolean windows, Clock clock, PluginLogger logger) {
        this.running = running;
        this.site = site;
        this.files = files;
        this.journal = new UpdateJournal(new PluginUpdateFiles(files), this::warnNotWritten);
        this.releases = new ReleaseJars(files, ReleaseTrust.of(keys, files).alsoRevokedIn(panelFiles), site.artifact(), downloader,
                () -> stopping);
        this.kept = new KeptJars(files, site.artifact());
        this.configured = configured;
        this.wayBack = new WayBack(panelFiles, logger);
        this.folder = folder;
        this.text = new SelfUpdateText(proxy);
        this.windows = windows;
        this.clock = clock;
        this.logger = logger;
        this.report = PluginUpdateReport.of(PluginUpdateStatus.CURRENT, running);
        this.worker = workerThread();
    }

    public static SelfUpdateAgent forPlugin(PluginHost host) {
        PluginLogger logger = host.logger();
        Path dataFolder = host.dataFolder();
        UpdateFiles files = new UpdateFiles(dataFolder);
        return new SelfUpdateAgent(ReleaseVersion.parse(PluginInfo.VERSION), host.updateSite(), files,
                new UpdateFiles(EmbeddedServerPaths.forPluginDataFolder(dataFolder).getDataDirectory()),
                new FolderClaim(files, logger), ReleaseKeys.bundled(),
                new ArtifactDownloader(new Logger(new DebugLogAdapter(logger))),
                config -> SelfUpdateSettings.read(config, dataFolder, logger), host.platformType().isProxy(),
                File.separatorChar == '\\', Clock.systemUTC(), logger);
    }

    @Override
    public Optional<StartupFailure> begin() {
        locateJar();
        try {
            folder.take();
            if (!Files.exists(files.pluginUpdateFile())) {
                tidy(PluginUpdateRecord.EMPTY);
                return Optional.empty();
            }
            PluginStart start = journal.recordStart(running, clock.instant());
            tidy(start.record());
            return react(start);
        } catch (UpdateStateException damaged) {
            forget(damaged);
        } catch (SelfUpdateException shared) {
            unavailable = shared;
        }
        return Optional.empty();
    }

    private Optional<StartupFailure> react(PluginStart start) {
        RefusedPluginVersion refused = start.record().refused();
        switch (start.event()) {
            case NOTHING_PENDING:
            case WAITING:
            case REPLACED_BY_HAND:
                return Optional.empty();
            case UPDATED:
                unconfirmed = start.record().current();
                return Optional.empty();
            case KEEPS_STOPPING:
                PluginUpdate stopped = start.record().current();
                unconfirmed = stopped;
                return stopped == null ? Optional.<StartupFailure>empty() : returnAtOnce(stopped);
            case RETURNED:
                if (refused != null && refused.problem() != PluginUpdateProblem.WITHDRAWN) {
                    String reason = refused.reason();
                    logger.warning(text.returned(refused.version(), running, reason == null ? "unknown" : reason));
                }
                return Optional.empty();
            case PUT_BACK:
                if (refused != null) logger.warning(text.putBack(refused.version(), running));
                return Optional.empty();
        }
        throw new IllegalStateException("Unhandled start " + start.event());
    }

    @Override
    public void configure(ConnectionConfig config, HostedPanel hosted) {
        panel = hosted;
        run(() -> {
            settings = configured.apply(config);
            reconcileSoon();
        });
    }

    @Override
    public void answered(PluginUpdateTarget next) {
        if (targets.answered(next)) reconcileSoon();
    }

    @Override
    public void pushed(PluginUpdateTarget next) {
        if (targets.pushed(next)) reconcileSoon();
    }

    @Override
    public void linkLost() {
        targets.linkLost();
    }

    @Override
    public void connected() {
        run(() -> {
            refusal = null;
            confirm();
            reconcileSoon();
        });
    }

    @Override
    public void refused(VersionCompatibility compatibility) {
        run(() -> {
            boolean changed = refusal != compatibility;
            refusal = compatibility;
            recordStarted();
            if (changed) reconcileSoon();
        });
    }

    @Override
    public void unreachable() {
        run(() -> {
            refusal = null;
            recordStarted();
        });
    }

    @Override
    public void startFailed(StartupFailure failure) {
        if (failure.isCausedByTheHost()) {
            run(this::recordStarted);
            return;
        }
        run(() -> {
            synchronized (changes) {
                PluginUpdate failed = unconfirmed;
                if (stopping || failed == null || failed.stage() == PluginUpdateStage.RETURNING) return;
                if (goBack(failed, PluginUpdateProblem.START_FAILED, failure.getReason())) {
                    logger.warning(text.didNotStart(failed, failure.getReason()));
                }
            }
        });
    }

    @Override
    public Optional<String> remedyFor(VersionCompatibility compatibility) {
        PluginUpdate installed = unconfirmed;
        if (compatibility == VersionCompatibility.SERVER_OLDER && installed != null) {
            return Optional.of(installed.stage() == PluginUpdateStage.RETURNING ? text.returnTo(installed.from()) : text.panelFollows());
        }
        if (compatibility != VersionCompatibility.PLUGIN_OLDER) return Optional.empty();
        PluginUpdateReport current = report;
        if (current.status() == PluginUpdateStatus.RESTART) return Optional.of(text.ready(current.version()));
        if (current.status() == PluginUpdateStatus.DOWNLOADING) return Optional.of(text.downloading(current.version()));
        return current.status() == PluginUpdateStatus.CURRENT ? nextDownload().map(text::downloading) : Optional.<String>empty();
    }

    private Optional<ReleaseVersion> nextDownload() {
        PluginUpdateTarget wanted = targets.current();
        SelfUpdateSettings chosen = settings;
        if (unavailable != null || wanted == null || chosen == null || !chosen.installs()) return Optional.empty();
        return Optional.of(wanted.version()).filter(next -> next.isNewerThan(running));
    }

    @Override
    public PluginUpdateReport report() {
        return report;
    }

    @Override
    public String describe() {
        return text.status(report);
    }

    @Override
    public Runnable onReportChanged(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    @Override
    public void shutdown() {
        stopping = true;
        worker.shutdown();
        try {
            if (!worker.awaitTermination(STOP_WAIT_MILLIS, TimeUnit.MILLISECONDS)) {
                logger.debug("The modl update download is still stopping");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        synchronized (changes) {
            if (unavailable == null) {
                journal.settle();
                finishWhileStopping();
            }
        }
        folder.release();
    }

    private void finishWhileStopping() {
        if (site.reloading() || replacedByHand()) {
            armed = null;
            takeOutOfUpdateFolder();
            return;
        }
        stayOnceThePanelMovedOn();
        JarFileToPlace ready = armed;
        armed = null;
        if (ready != null) swapIn(ready);
    }

    private void stayOnceThePanelMovedOn() {
        PluginUpdate returning = unconfirmed;
        if (returning == null || returning.stage() != PluginUpdateStage.RETURNING
                || wayBack.leadsFrom(returning.to(), returning.from())) {
            return;
        }
        armed = null;
        takeOutOfUpdateFolder(returning.from());
        unconfirmed = returning.started();
        journal.decideCurrent(PluginUpdate::started);
        logger.warning(text.staysBecauseOfThePanel(returning));
    }

    private boolean replacedByHand() {
        RunningJar located = jar;
        return located != null && !located.unchanged();
    }

    private void reconcileSoon() {
        if (!reconciling.compareAndSet(false, true)) return;
        run(() -> {
            reconciling.set(false);
            reconcile();
        });
    }

    private void reconcile() {
        PluginUpdateTarget wanted = targets.current();
        SelfUpdateSettings chosen = settings;
        if (stopping || wanted == null || chosen == null) return;
        SelfUpdateException impossible = unavailable;
        if (impossible != null) {
            reportUnavailable(wanted, chosen, impossible);
            return;
        }
        cancelRetry.run();
        cancelRetry = SelfUpdateAgent::nothingScheduled;
        if (!journal.settle()) retryAfter(BLOCKED_RETRY_MINUTES);
        try {
            int order = wanted.version().compareTo(running);
            if (order > 0) {
                follow(wanted, chosen);
            } else {
                stay(wanted, order == 0);
            }
        } catch (SelfUpdateException blocked) {
            onBlocked(wanted, blocked);
        } catch (UpdateStateException damaged) {
            onBlocked(wanted, new SelfUpdateException(PluginUpdateProblem.OTHER, Throwables.describe(damaged), damaged));
        } catch (IOException unwritable) {
            onBlocked(wanted, DiskProblem.of(files.root(), unwritable));
        } catch (CancellationException stoppingNow) {
            logger.debug("The modl update download stopped because the server is stopping");
        }
    }

    private void reportUnavailable(PluginUpdateTarget wanted, SelfUpdateSettings chosen, SelfUpdateException impossible) {
        if (!wanted.version().isNewerThan(running)) {
            report(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, running));
        } else if (!chosen.installs()) {
            report(PluginUpdateReport.blocked(wanted.version(), PluginUpdateProblem.TURNED_OFF));
        } else {
            report(impossible.report(wanted.version()));
            warnOnce(text.blocked(wanted.version(), impossible.reason()));
        }
    }

    private void stay(PluginUpdateTarget wanted, boolean sameVersion) throws IOException {
        synchronized (changes) {
            if (stopping) return;
            PluginUpdate installed = unconfirmed;
            if (installed == null) {
                dropPrepared();
            } else if (sameVersion) {
                keepInstalled(installed, wanted);
            } else if (!wanted.version().compatibleWith(running)) {
                withdraw(installed);
            }
            if (isReturning(unconfirmed)) return;
        }
        report(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, running));
    }

    private void keepInstalled(PluginUpdate installed, PluginUpdateTarget wanted) throws IOException {
        if (installed.stage() != PluginUpdateStage.RETURNING || installed.problem() != PluginUpdateProblem.WITHDRAWN) return;
        armed = null;
        takeOutOfUpdateFolder(installed.from());
        unconfirmed = journal.changeCurrent(update -> update.forAttempt(wanted.attempt()).started());
    }

    private static boolean isReturning(@Nullable PluginUpdate installed) {
        return installed != null && installed.stage() == PluginUpdateStage.RETURNING;
    }

    private boolean withdraw(PluginUpdate installed) {
        if (installed.stage() == PluginUpdateStage.RETURNING) return true;
        if (!goBack(installed, PluginUpdateProblem.WITHDRAWN, "the update was cancelled")) return false;
        logger.warning(text.cancelled(installed));
        return true;
    }

    private boolean waitsForThePanel(PluginUpdate installed, PluginUpdateTarget wanted) {
        if (refusal == null || wanted.version().compatibleWith(running)) return true;
        if (refusal == VersionCompatibility.SERVER_OLDER) {
            synchronized (changes) {
                if (stopping || withdraw(installed)) return true;
            }
        }
        confirm();
        return false;
    }

    private void follow(PluginUpdateTarget wanted, SelfUpdateSettings chosen) throws SelfUpdateException, IOException {
        PluginUpdate installed = unconfirmed;
        if (installed != null && waitsForThePanel(installed, wanted)) return;
        if (!chosen.installs()) {
            drop();
            report(PluginUpdateReport.blocked(wanted.version(), PluginUpdateProblem.TURNED_OFF));
            return;
        }
        PluginUpdateRecord record = recorded();
        RefusedPluginVersion refused = record.refused();
        if (refused != null && refused.refuses(wanted)) {
            drop();
            report(PluginUpdateReport.failed(wanted.version(), refused.problem()));
            return;
        }
        PluginUpdate prepared = record.current();
        if (prepared != null && !prepared.to().equals(wanted.version())) {
            failedDownloads = 0;
            drop();
        } else if (prepared != null && prepared.attempt() == wanted.attempt() && prepared.cannotBePlaced()) {
            PluginUpdateProblem problem = prepared.problem();
            throw new SelfUpdateException(problem == null ? PluginUpdateProblem.NOT_WRITABLE : problem, String.valueOf(prepared.failure()));
        }
        JarFileToPlace ready = prepare(wanted, chosen);
        if (wanted.equals(targets.current())) finishPreparing(wanted, ready);
    }

    private JarFileToPlace prepare(PluginUpdateTarget wanted, SelfUpdateSettings chosen) throws SelfUpdateException, IOException {
        ReleaseVersion next = wanted.version();
        if (!releases.signedUpdatesOnly()) {
            throw new SelfUpdateException(PluginUpdateProblem.UNSIGNED_BUILD, "this modl was built without the keys that prove a"
                    + " release is real, so replace the file by hand");
        }
        RunningJar current = requireJar();
        requireSwap().requirePossible();
        if (!report.status().prepared() || !report.version().equals(next)) {
            report(PluginUpdateReport.of(PluginUpdateStatus.DOWNLOADING, next));
        }
        ReleaseSource source = sourceOf(chosen);
        SignedRelease release = releases.release(next, source);
        panel.requireUpdatable(release);
        openRecord(wanted);
        DiskProblem.requireFree(files.root(), releases.bytesToWrite(release) + current.size() + SPARE_BYTES);
        JarFileToPlace downloaded = releases.jar(release, source);
        ServerRequirements.requireMetBy(site, release, downloaded.getFile());
        kept.keep(current, running);
        if (!next.compatibleWith(running)) panel.prepare(next, () -> stopping);
        return downloaded;
    }

    private void openRecord(PluginUpdateTarget wanted) throws IOException {
        journal.change(record -> {
            PluginUpdate known = record.current();
            if (known == null) return record.with(PluginUpdate.staged(running, wanted, clock.instant()));
            return known.attempt() == wanted.attempt() ? record : record.with(known.forAttempt(wanted.attempt()));
        });
    }

    private static ReleaseSource sourceOf(SelfUpdateSettings chosen) throws SelfUpdateException {
        try {
            return chosen.source();
        } catch (EmbeddedServerException invalid) {
            throw new SelfUpdateException(PluginUpdateProblem.DOWNLOAD_FAILED, Throwables.describe(invalid), invalid);
        }
    }

    private void finishPreparing(PluginUpdateTarget wanted, JarFileToPlace next) throws SelfUpdateException, IOException {
        synchronized (changes) {
            if (stopping) return;
            failedDownloads = 0;
            if (wanted.install()) {
                arm(next);
            } else {
                disarm();
            }
        }
        if (wanted.install()) {
            report(PluginUpdateReport.of(PluginUpdateStatus.RESTART, wanted.version()));
            String ready = text.ready(wanted.version());
            if (announced.add(ready)) logger.info(ready);
        } else {
            report(PluginUpdateReport.of(PluginUpdateStatus.READY, wanted.version()));
        }
    }

    private void arm(JarFileToPlace next) throws SelfUpdateException, IOException {
        JarSwap swapping = requireSwap();
        if (!swapping.appliedByTheServer()) {
            armed = next;
            return;
        }
        journal.changeCurrent(update -> update.stage() == PluginUpdateStage.PLACED ? update : update.placed());
        try {
            swapping.place(next.getFile(), next.getSha256());
        } catch (SelfUpdateException notPlaced) {
            journal.changeCurrent(PluginUpdate::notPlaced);
            throw notPlaced;
        }
    }

    private void disarm() throws IOException {
        armed = null;
        PluginUpdate prepared = recorded().current();
        if (prepared == null) return;
        takeOutOfUpdateFolder(prepared.to());
        if (prepared.stage() == PluginUpdateStage.PLACED) journal.changeCurrent(PluginUpdate::notPlaced);
    }

    private void drop() throws IOException {
        synchronized (changes) {
            if (!stopping) dropPrepared();
        }
    }

    private void dropPrepared() throws IOException {
        if (recorded().current() == null) return;
        disarm();
        journal.change(PluginUpdateRecord::withoutUpdate);
        tidy(PluginUpdateRecord.EMPTY);
    }

    private boolean goBack(PluginUpdate update, PluginUpdateProblem problem, String reason) {
        Optional<JarFileToPlace> previous = kept.find(update.from());
        if (!previous.isPresent() || !wayBack.leadsFrom(update.to(), update.from())) {
            report(PluginUpdateReport.failed(update.to(), problem));
            return false;
        }
        try {
            JarSwap swapping = requireSwap();
            unconfirmed = update.returning(problem, reason);
            journal.decideCurrent(recorded -> recorded.returning(problem, reason));
            armed = previous.get();
            if (swapping.appliedByTheServer()) {
                swapping.place(previous.get().getFile(), previous.get().getSha256());
                armed = null;
            }
        } catch (SelfUpdateException impossible) {
            logger.warning(text.notPutBack(update.from(), impossible.reason()));
            report(PluginUpdateReport.failed(update.to(), problem));
            return false;
        }
        report(PluginUpdateReport.of(PluginUpdateStatus.RESTART, update.from()));
        return true;
    }

    private Optional<StartupFailure> returnAtOnce(PluginUpdate stopped) {
        String reason = text.keptStopping(stopped);
        synchronized (changes) {
            if (!goBack(stopped, PluginUpdateProblem.START_FAILED, reason)) return Optional.empty();
            JarFileToPlace previous = armed;
            if (previous != null && !swapIn(previous)) {
                report(PluginUpdateReport.failed(stopped.to(), PluginUpdateProblem.START_FAILED));
                return Optional.empty();
            }
            armed = null;
        }
        return Optional.of(StartupFailure.of(reason, text.returnTo(stopped.from())));
    }

    private boolean swapIn(JarFileToPlace ready) {
        PluginUpdate returning = unconfirmed;
        try {
            if (returning == null) countPlacement();
            JarSwap swapping = requireSwap();
            swapping.requirePossible();
            swapping.place(ready.getFile(), ready.getSha256());
            return true;
        } catch (SelfUpdateException impossible) {
            if (returning == null) {
                onPlacementFailed(impossible);
            } else {
                logger.warning(text.notPutBack(returning.from(), impossible.reason()));
            }
            return false;
        }
    }

    private void countPlacement() throws SelfUpdateException {
        try {
            journal.changeCurrent(PluginUpdate::placed);
        } catch (IOException unwritable) {
            throw DiskProblem.of(files.pluginUpdateFile(), unwritable);
        }
    }

    private void onPlacementFailed(SelfUpdateException problem) {
        journal.decideCurrent(update -> update.placementFailed(problem.problem(), problem.reason()));
        PluginUpdateTarget wanted = targets.current();
        if (wanted != null) logger.warning(text.blocked(wanted.version(), problem.reason()));
    }

    private void takeOutOfUpdateFolder() {
        try {
            PluginUpdate installed = unconfirmed;
            if (installed == null) {
                disarm();
            } else if (installed.stage() == PluginUpdateStage.RETURNING) {
                takeOutOfUpdateFolder(installed.from());
            }
        } catch (IOException unreadable) {
            logger.debug("modl could not take its update back before the reload: " + unreadable.getMessage());
        }
    }

    private void takeOutOfUpdateFolder(ReleaseVersion version) {
        JarSwap swapping = swap;
        Optional<JarFileToPlace> file = kept.find(version);
        if (swapping != null && file.isPresent()) swapping.withdraw(file.get().getSha256());
    }

    private void confirm() {
        synchronized (changes) {
            PluginUpdate installed = unconfirmed;
            if (stopping || installed == null) return;
            if (installed.stage() == PluginUpdateStage.RETURNING) {
                armed = null;
                takeOutOfUpdateFolder(installed.from());
            }
            unconfirmed = null;
            tidy(journal.decide(record -> record.accepting(installed, clock.instant())));
            logger.info(text.updated(installed));
        }
    }

    private void recordStarted() {
        PluginUpdate installed = unconfirmed;
        if (installed == null || installed.stage() != PluginUpdateStage.STARTING) return;
        synchronized (changes) {
            unconfirmed = installed.started();
            journal.decideCurrent(update -> update.stage() == PluginUpdateStage.STARTING ? update.started() : update);
        }
    }

    private void warnNotWritten(IOException unwritable) {
        Path file = files.pluginUpdateFile();
        if (announced.add(file.toString())) logger.warning(text.notWritten(file, Throwables.describe(unwritable)));
    }

    private void warnOnce(String line) {
        if (announced.add(line)) logger.warning(line);
    }

    private void onBlocked(PluginUpdateTarget wanted, SelfUpdateException blocked) {
        synchronized (changes) {
            if (stopping) return;
            try {
                disarm();
            } catch (IOException unreadable) {
                logger.debug("modl could not take back its prepared update: " + unreadable.getMessage());
            }
        }
        report(blocked.report(wanted.version()));
        boolean download = blocked.problem() == PluginUpdateProblem.DOWNLOAD_FAILED;
        if (download) failedDownloads++;
        String line = text.blocked(wanted.version(), blocked.reason());
        if (download && failedDownloads <= QUIET_DOWNLOAD_FAILURES) {
            logger.debug(line);
        } else if (announced.add(wanted.version() + " " + blocked.problem())) {
            logger.warning(line);
        }
        retryAfter(download ? DOWNLOAD_RETRY_MINUTES[Math.min(failedDownloads, DOWNLOAD_RETRY_MINUTES.length) - 1] : BLOCKED_RETRY_MINUTES);
    }

    private void retryAfter(long minutes) {
        cancelRetry.run();
        try {
            cancelRetry = Scheduling.after(worker, this::reconcile, minutes, TimeUnit.MINUTES, logger);
        } catch (RejectedExecutionException stoppingNow) {
            logger.debug("The modl update is not tried again because the server is stopping");
        }
    }

    private void locateJar() {
        try {
            RunningJar located = RunningJar.at(site.runningJar());
            jar = located;
            swap = site.usesUpdateFolder() ? new UpdateFolderSwap(located, site.updateFolder()) : new StopSwap(located, windows);
        } catch (SelfUpdateException unknown) {
            jarProblem = unknown;
        }
    }

    private RunningJar requireJar() throws SelfUpdateException {
        RunningJar located = jar;
        if (located == null) throw missingJar();
        return located;
    }

    private JarSwap requireSwap() throws SelfUpdateException {
        JarSwap known = swap;
        if (known == null) throw missingJar();
        return known;
    }

    private SelfUpdateException missingJar() {
        SelfUpdateException problem = jarProblem;
        return problem != null ? problem : SelfUpdateException.withoutJar();
    }

    private PluginUpdateRecord recorded() throws UpdateStateException {
        return journal.read();
    }

    private void tidy(PluginUpdateRecord record) {
        List<Path> remaining = files.deleteVersionsExcept(record.versionsInUse());
        if (!remaining.isEmpty()) logger.debug("modl could not remove the update files in " + remaining);
        JarSwap swapping = swap;
        if (swapping != null) swapping.removeLeftovers();
    }

    private void forget(UpdateStateException damaged) {
        try {
            if (journal.discardDamaged()) {
                logger.debug("modl forgets its last update because " + damaged.getMessage());
                return;
            }
        } catch (IOException undeletable) {
            logger.debug("modl could not remove " + files.pluginUpdateFile() + ": " + undeletable.getMessage());
        }
        unavailable = new SelfUpdateException(PluginUpdateProblem.OTHER, "this modl cannot read " + files.pluginUpdateFile(), damaged);
    }

    private void report(PluginUpdateReport next) {
        if (next.equals(report)) return;
        report = next;
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException failure) {
                logger.warning("modl could not pass on its update state", failure);
            }
        }
    }

    private void run(Runnable task) {
        try {
            Scheduling.after(worker, task, 0, TimeUnit.MILLISECONDS, logger);
        } catch (RejectedExecutionException stoppingNow) {
            logger.debug("A modl update step was skipped because the server is stopping");
        }
    }

    private static ScheduledThreadPoolExecutor workerThread() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            thread.setContextClassLoader(SelfUpdateAgent.class.getClassLoader());
            return thread;
        });
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    private static void nothingScheduled() {
    }
}
