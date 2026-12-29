package gg.modl.minecraft.core.selfupdate;

import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.logging.Logger;
import gg.modl.minecraft.core.boot.PluginHost;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.embedded.EmbeddedServerPaths;
import gg.modl.minecraft.core.embedded.payload.DebugLogAdapter;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.plugin.PluginStart;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStage;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.plugin.RefusedPluginVersion;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.state.PluginUpdateFiles;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

public final class SelfUpdateAgent implements SelfUpdate {
    private static final int QUIET_DOWNLOAD_FAILURES = 2;
    private static final long[] DOWNLOAD_RETRY_MINUTES = {1, 5, 15, 60};
    private static final long BLOCKED_RETRY_MINUTES = 60;

    private final ReleaseVersion running;
    private final UpdateFiles files;
    private final UpdateJournal journal;
    private final ServerJar jar;
    private final PreparedUpdate prepared;
    private final InstalledUpdate installed;
    private final UpdatePreparation preparation;
    private final FolderClaim folder;
    private final UpdateTargets targets = new UpdateTargets();
    private final Function<ConnectionConfig, SelfUpdateSettings> configured;
    private final SelfUpdateText text;
    private final Clock clock;
    private final PluginLogger logger;
    private final UpdateNotices notices;
    private final UpdateReporter reporter;
    private final UpdateWorker worker;
    private final AtomicBoolean reconciling = new AtomicBoolean();
    private final Object changes = new Object();

    private volatile @Nullable SelfUpdateSettings settings;
    private volatile HostedPanel panel = HostedPanel.NONE;
    private volatile boolean stopping;
    private volatile @Nullable SelfUpdateException unavailable;
    private @Nullable VersionCompatibility refusal;
    private int failedDownloads;

    SelfUpdateAgent(ReleaseVersion running, UpdateSite site, UpdateFiles files, UpdateFiles panelFiles, FolderClaim folder,
                    ReleaseKeys keys, ArtifactDownloader downloader, Function<ConnectionConfig, SelfUpdateSettings> configured,
                    boolean proxy, boolean windows, Clock clock, PluginLogger logger) {
        this.running = running;
        this.files = files;
        this.configured = configured;
        this.folder = folder;
        this.text = new SelfUpdateText(proxy);
        this.clock = clock;
        this.logger = logger;
        this.notices = new UpdateNotices(logger);
        this.reporter = new UpdateReporter(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, running), logger);
        this.worker = new UpdateWorker(logger);
        this.journal = new UpdateJournal(new PluginUpdateFiles(files), this::warnNotWritten);
        this.jar = new ServerJar(site, files, windows, logger);
        this.prepared = new PreparedUpdate(running, journal, files.pluginUpdateFile(), jar, text, clock, logger);
        this.installed = new InstalledUpdate(running, journal, jar, new WayBack(panelFiles, logger), reporter, text, clock, logger);
        ReleaseJars releases = new ReleaseJars(files, ReleaseTrust.of(keys, files).alsoRevokedIn(panelFiles), site.artifact(),
                downloader, () -> stopping);
        this.preparation = new UpdatePreparation(running, site, files.root(), releases, jar, prepared, reporter, () -> stopping);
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
        jar.locate();
        try {
            folder.take();
            if (!Files.exists(files.pluginUpdateFile())) {
                jar.tidy(PluginUpdateRecord.EMPTY);
                return Optional.empty();
            }
            PluginStart start = journal.recordStart(running, clock.instant());
            jar.tidy(start.record());
            synchronized (changes) {
                return installed.began(start);
            }
        } catch (UpdateStateException damaged) {
            forget(damaged);
        } catch (SelfUpdateException shared) {
            unavailable = shared;
        }
        return Optional.empty();
    }

    @Override
    public void configure(ConnectionConfig config, HostedPanel hosted) {
        panel = hosted;
        worker.run(() -> {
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
        worker.run(() -> {
            refusal = null;
            confirm();
            reconcileSoon();
        });
    }

    @Override
    public void refused(VersionCompatibility compatibility) {
        worker.run(() -> {
            boolean changed = refusal != compatibility;
            refusal = compatibility;
            recordStarted();
            if (changed) reconcileSoon();
        });
    }

    @Override
    public void unreachable() {
        worker.run(() -> {
            refusal = null;
            recordStarted();
        });
    }

    @Override
    public void startFailed(StartupFailure failure) {
        if (failure.isCausedByTheHost()) {
            worker.run(this::recordStarted);
            return;
        }
        worker.run(() -> {
            synchronized (changes) {
                if (!stopping) installed.startFailed(failure.getReason());
            }
        });
    }

    @Override
    public Optional<String> remedyFor(VersionCompatibility compatibility) {
        PluginUpdate update = installed.unconfirmed();
        if (compatibility == VersionCompatibility.SERVER_OLDER && update != null) {
            return Optional.of(update.stage() == PluginUpdateStage.RETURNING ? text.returnTo(update.from()) : text.panelFollows());
        }
        if (compatibility != VersionCompatibility.PLUGIN_OLDER) return Optional.empty();
        PluginUpdateReport current = reporter.current();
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
        return reporter.current();
    }

    @Override
    public String describe() {
        return text.status(reporter.current());
    }

    @Override
    public Runnable onReportChanged(Runnable listener) {
        return reporter.onChanged(listener);
    }

    @Override
    public void shutdown() {
        stopping = true;
        worker.stop();
        synchronized (changes) {
            if (unavailable == null) {
                journal.settle();
                finishWhileStopping();
            }
        }
        folder.release();
    }

    private void finishWhileStopping() {
        if (jar.mustStayAsItIs()) {
            disarmBeforeTheReload();
            return;
        }
        installed.stayOnceThePanelMovedOn();
        Optional<JarFileToPlace> ready = jar.armed();
        jar.disarm();
        if (!ready.isPresent()) return;
        if (installed.isUnconfirmed()) {
            installed.putBack(ready.get());
        } else {
            prepared.install(ready.get(), targets.current());
        }
    }

    private void disarmBeforeTheReload() {
        if (installed.isUnconfirmed()) {
            installed.disarm();
            return;
        }
        try {
            prepared.disarm();
        } catch (IOException unreadable) {
            logger.debug("modl could not take its update back before the reload: " + unreadable.getMessage());
        }
    }

    private void confirm() {
        synchronized (changes) {
            if (!stopping) installed.confirm();
        }
    }

    private void recordStarted() {
        synchronized (changes) {
            installed.recordStarted();
        }
    }

    private void reconcileSoon() {
        if (!reconciling.compareAndSet(false, true)) return;
        worker.run(() -> {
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
        worker.cancelRetry();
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
            reporter.report(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, running));
        } else if (!chosen.installs()) {
            reporter.report(PluginUpdateReport.blocked(wanted.version(), PluginUpdateProblem.TURNED_OFF));
        } else {
            reporter.report(impossible.report(wanted.version()));
            notices.warnOnce(text.blocked(wanted.version(), impossible.reason()));
        }
    }

    private void stay(PluginUpdateTarget wanted, boolean sameVersion) throws IOException {
        synchronized (changes) {
            if (stopping) return;
            if (!installed.isUnconfirmed()) {
                prepared.drop();
            } else if (sameVersion) {
                installed.stayFor(wanted);
            } else if (!wanted.version().compatibleWith(running)) {
                installed.withdraw();
            }
            if (installed.isReturning()) return;
        }
        reporter.report(PluginUpdateReport.of(PluginUpdateStatus.CURRENT, running));
    }

    private void follow(PluginUpdateTarget wanted, SelfUpdateSettings chosen) throws SelfUpdateException, IOException {
        if (installed.isUnconfirmed() && waitsForThePanel(wanted)) return;
        if (!chosen.installs()) {
            drop();
            reporter.report(PluginUpdateReport.blocked(wanted.version(), PluginUpdateProblem.TURNED_OFF));
            return;
        }
        PluginUpdateRecord record = journal.read();
        RefusedPluginVersion refused = record.refused();
        if (refused != null && refused.refuses(wanted)) {
            drop();
            reporter.report(PluginUpdateReport.failed(wanted.version(), refused.problem()));
            return;
        }
        PluginUpdate known = record.current();
        if (known != null && !known.to().equals(wanted.version())) {
            failedDownloads = 0;
            drop();
        } else if (known != null && known.attempt() == wanted.attempt() && known.cannotBePlaced()) {
            PluginUpdateProblem problem = known.problem();
            throw new SelfUpdateException(problem == null ? PluginUpdateProblem.NOT_WRITABLE : problem, String.valueOf(known.failure()));
        }
        JarFileToPlace ready = preparation.prepare(wanted, chosen, panel);
        if (wanted.equals(targets.current())) finishPreparing(wanted, ready);
    }

    private boolean waitsForThePanel(PluginUpdateTarget wanted) {
        if (refusal == null || wanted.version().compatibleWith(running)) return true;
        if (refusal == VersionCompatibility.SERVER_OLDER) {
            synchronized (changes) {
                if (stopping || installed.withdraw()) return true;
            }
        }
        confirm();
        return false;
    }

    private void drop() throws IOException {
        synchronized (changes) {
            if (!stopping) prepared.drop();
        }
    }

    private void finishPreparing(PluginUpdateTarget wanted, JarFileToPlace next) throws SelfUpdateException, IOException {
        synchronized (changes) {
            if (stopping) return;
            failedDownloads = 0;
            if (wanted.install()) {
                prepared.arm(next);
            } else {
                prepared.disarm();
            }
        }
        if (wanted.install()) {
            reporter.report(PluginUpdateReport.of(PluginUpdateStatus.RESTART, wanted.version()));
            notices.infoOnce(text.ready(wanted.version()));
        } else {
            reporter.report(PluginUpdateReport.of(PluginUpdateStatus.READY, wanted.version()));
        }
    }

    private void onBlocked(PluginUpdateTarget wanted, SelfUpdateException blocked) {
        synchronized (changes) {
            if (stopping) return;
            try {
                prepared.disarm();
            } catch (IOException unreadable) {
                logger.debug("modl could not take back its prepared update: " + unreadable.getMessage());
            }
        }
        reporter.report(blocked.report(wanted.version()));
        boolean download = blocked.problem() == PluginUpdateProblem.DOWNLOAD_FAILED;
        if (download) failedDownloads++;
        String line = text.blocked(wanted.version(), blocked.reason());
        if (download && failedDownloads <= QUIET_DOWNLOAD_FAILURES) {
            logger.debug(line);
        } else {
            notices.warnOnce(wanted.version() + " " + blocked.problem(), line);
        }
        retryAfter(download ? DOWNLOAD_RETRY_MINUTES[Math.min(failedDownloads, DOWNLOAD_RETRY_MINUTES.length) - 1] : BLOCKED_RETRY_MINUTES);
    }

    private void retryAfter(long minutes) {
        worker.retryAfter(minutes, this::reconcile);
    }

    private void warnNotWritten(IOException unwritable) {
        Path file = files.pluginUpdateFile();
        notices.warnOnce(file.toString(), text.notWritten(file, Throwables.describe(unwritable)));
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
}
