package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.BackendEndpointResolver;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.payload.DownloadProgress;
import gg.modl.minecraft.core.embedded.payload.InstalledPayload;
import gg.modl.minecraft.core.embedded.payload.LibraryRetention;
import gg.modl.minecraft.core.embedded.payload.VerifiedArchive;
import gg.modl.minecraft.core.util.Hex;
import gg.modl.minecraft.core.util.JavaRuntime;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.host.BuildContract;
import gg.modl.update.host.EmbeddedHostContract.Inputs;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.version.ReleaseVersion;
import lombok.Builder;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;

@Builder
public final class EmbeddedServerHost {
    private static final String ENTRYPOINT_CLASS = "gg.modl.backend.embedded.EmbeddedServer";
    private static final long RECOMMENDED_MAX_HEAP_BYTES = 2L * 1024 * 1024 * 1024;
    private static final long BYTES_PER_MEBIBYTE = 1024L * 1024;
    private static final int INTERNAL_KEY_BYTES = 32;
    static final long PORT_RELEASE_WAIT_MILLIS = 10_000;

    private final EmbeddedSettings settings;
    private final EmbeddedServerPaths paths;
    private final ReleaseArtifacts artifacts;
    private final StartJournal journal;
    private final OwnedDirectories directories;
    private final EmbeddedUpdateSupervisor updates;
    private final PanelRestarts restarts;
    private final String internalApiKey;
    @Builder.Default
    private final Map<String, String> forwardedSwitches = Collections.emptyMap();
    @Builder.Default
    private final long portReleaseWaitMillis = PORT_RELEASE_WAIT_MILLIS;
    private final LongSupplier nanoClock;
    private final StartupProgress progress;
    private final LockHeartbeat heartbeat;
    @Builder.Default
    private final Function<String, String> environment = System::getenv;
    private final String configPath;
    private final PluginLogger logger;

    public CompletableFuture<EmbeddedServerHandle> start() {
        CompletableFuture<EmbeddedServerHandle> started = new CompletableFuture<>();
        Thread launcher = new Thread(() -> launch(started), "modl-embedded-server");
        launcher.setDaemon(false);
        launcher.start();
        return started;
    }

    private void launch(CompletableFuture<EmbeddedServerHandle> started) {
        EmbeddedServerHandle handle;
        try {
            handle = startServer(started);
        } catch (Throwable failure) {
            if (!started.isCancelled()) started.completeExceptionally(asStartupFailure(failure));
            return;
        }
        if (started.isCancelled()) {
            handle.close();
            return;
        }
        logger.info(portNotice().listening());
        if (!started.complete(handle)) handle.close();
    }

    private EmbeddedServerHandle startServer(CompletableFuture<EmbeddedServerHandle> started) throws Exception {
        heartbeat.stop();
        progress.beginStart();
        journal.newLaunch();
        requireSupportedJava();
        warnOnSmallHeap();
        EmbeddedServerLock lock = lock(started);
        try {
            progress.advance();
            PortProbe.awaitAvailable(settings.bind(), configPath, portReleaseWaitMillis);
            return startPlanned(plan(), lock, started);
        } catch (Throwable failure) {
            lock.close();
            throw failure;
        }
    }

    private EmbeddedServerLock lock(CompletableFuture<EmbeddedServerHandle> started) {
        progress.waitingForPreviousStart(true);
        EmbeddedServerLock lock;
        try {
            lock = EmbeddedServerLock.acquire(paths.getLockFile(), started::isCancelled);
        } finally {
            progress.waitingForPreviousStart(false);
        }
        heartbeat.follow(lock);
        return lock;
    }

    private PayloadPlan plan() throws IOException {
        return journal.plan(artifacts.pin().version());
    }

    private EmbeddedServerHandle startPlanned(PayloadPlan plan, EmbeddedServerLock lock,
                                              CompletableFuture<EmbeddedServerHandle> started) throws Exception {
        journal.planned(plan);
        InstalledPayload installed;
        try {
            installed = prepare(plan, started);
        } catch (EmbeddedServerException unavailable) {
            if (!plan.attemptsUpdate() || !journal.hasStagedUpdate()) throw unavailable;
            if (unavailable.failureClass().defersUpdate()) return startDeferringTheUpdate(plan, unavailable, lock, started);
            if (unavailable.failureClass().abandonsUpdate()) return startFallback(plan, unavailable, lock, started);
            throw unavailable;
        }
        BackendEndpoint endpoint = BackendEndpointResolver.embedded(settings, internalApiKey);
        Map<String, Object> inputs = contractInputs();
        requireStillWanted(started);
        progress.advance();
        journal.begin(plan);
        EmbeddedServerHandle handle;
        try {
            handle = EmbeddedServerHandle.start(installed.getJars(), lock, endpoint, logger,
                    serverClassLoader -> entrypoint(serverClassLoader).apply(inputs));
        } catch (Exception | LinkageError failure) {
            if (!plan.attemptsUpdate() || !EmbeddedServerException.classOf(failure).consumesUpdateAttempt()) throw failure;
            return startFallback(plan, failure, lock, started);
        }
        if (plan.attemptsUpdate()) finishUpdate(plan, installed);
        return handle;
    }

    private EmbeddedServerHandle startDeferringTheUpdate(PayloadPlan update, EmbeddedServerException unavailable,
                                                         EmbeddedServerLock lock, CompletableFuture<EmbeddedServerHandle> started)
            throws Exception {
        PayloadPlan current = PayloadPlan.deferringTheUpdate(artifacts.pin().version(), journal.read());
        logger.warning("The update to " + update.describe() + " cannot be prepared (" + Throwables.describe(unavailable) + "). Starting "
                + current.describe() + "; modl tries the update again on the next start.");
        return startPlanned(current, lock, started);
    }

    private EmbeddedServerHandle startFallback(PayloadPlan failed, Throwable failure, EmbeddedServerLock lock,
                                               CompletableFuture<EmbeddedServerHandle> started) throws Exception {
        requireStillWanted(started);
        String reason = Throwables.describe(failure);
        Optional<String> refusal = journal.rollBackAfterStartFailure(failed.transactionId(), reason);
        if (refusal.isPresent()) {
            throw new EmbeddedServerException(failed.describe() + " did not start (" + reason + "). " + refusal.get()
                    + " Details are in " + paths.serverLog() + ".", failure);
        }
        progress.beginStart();
        PayloadPlan fallback = plan();
        logger.warning(failed.describe() + " did not start (" + reason + "). Returning to " + fallback.describe() + ".");
        PortProbe.awaitAvailable(settings.bind(), configPath, portReleaseWaitMillis);
        return startPlanned(fallback, lock, started);
    }

    private InstalledPayload prepare(PayloadPlan plan, CompletableFuture<EmbeddedServerHandle> started) throws IOException {
        try (VerifiedArchive archive = acquire(plan, started)) {
            if (plan.runsCommittedUpdate()) {
                logger.info(journal.installedUpdateNotice(plan.version(), artifacts.pin().version()));
            }
            InstalledPayload installed = install(archive, plan, started);
            directories.sweepForStart(artifacts.pin().version(), plan.versionsInUse());
            return installed;
        }
    }

    private VerifiedArchive acquire(PayloadPlan plan, CompletableFuture<EmbeddedServerHandle> started) throws IOException {
        if (plan.source() == PayloadPlan.Source.PINNED) return artifacts.pinned(started::isCancelled);
        SignedRelease release = artifacts.signedRelease(plan.version(), plan.runsInstalledVersion(), started::isCancelled);
        if (plan.runsCommittedUpdate()) requireEligible(release);
        return artifacts.release(release, started::isCancelled);
    }

    private void requireEligible(SignedRelease release) {
        ReleaseVersion host = artifacts.pin().version();
        UpdateEligibility eligibility = EmbeddedEligibility.decide(release, host, release.version(),
                artifacts.trust().installedKeyIds());
        if (!eligibility.installable()) {
            throw new EmbeddedServerException("The installed update cannot run on this plugin: "
                    + EmbeddedEligibility.refusal(eligibility, release.version(), host));
        }
    }

    private InstalledPayload install(VerifiedArchive archive, PayloadPlan plan, CompletableFuture<EmbeddedServerHandle> started) {
        DownloadProgress downloads = new DownloadProgress(logger, nanoClock, progress::advance);
        InstalledPayload installed;
        try {
            LibraryRetention retention = updates.preparing() ? LibraryRetention.KEEP_OTHERS : plan.libraries();
            installed = archive.payload().install(downloads, started::isCancelled, retention);
        } catch (ArtifactMismatchException corrupt) {
            throw EmbeddedServerException.integrity(plan.source() == PayloadPlan.Source.PINNED
                    ? corrupt.getMessage() + " Replace the modl plugin jar with a complete build."
                    : String.valueOf(corrupt.getMessage()), corrupt);
        } catch (IOException unwritable) {
            throw EmbeddedServerException.acquisition("The built-in panel could not install its libraries to "
                    + paths.getLibraryDirectory() + " (" + unwritable.getMessage() + "). Free disk space or fix the permissions"
                    + " of " + paths.getLibraryDirectory() + "; modl tries again on the next start.", unwritable);
        }
        if (installed.changedAnything()) {
            String downloaded = installed.getDownloadedCount() > 0 ? " (" + downloads.summary() + ")" : "";
            logger.info("Installed modl server " + installed.getVersion() + " libraries to " + paths.getLibraryDirectory()
                    + downloaded);
        }
        return installed;
    }

    private void finishUpdate(PayloadPlan updated, InstalledPayload installed) {
        try {
            if (journal.committed(updated.transactionId())) directories.removeStaleLibraries(installed.libraryFileNames());
        } catch (IOException unfinished) {
            logger.debug("Could not tidy up after the update to " + updated.describe() + ": " + unfinished.getMessage());
        }
    }

    private PanelPortNotice portNotice() {
        return new PanelPortNotice(settings, configPath, environment);
    }

    Map<String, Object> contractInputs() throws IOException {
        ReleaseTrust trust = artifacts.trust();
        List<String> keyIds = new ArrayList<>(new TreeSet<>(trust.keys().keyIds()));
        Inputs.Builder inputs = Inputs.builder(EmbeddedServerProperties.of(settings, paths, internalApiKey,
                                portNotice().gameHostHint(), forwardedSwitches),
                        new EmbeddedLogSink(logger), progress::report, artifacts.pin().version(), keyIds)
                .panelRestart(() -> restarts.request(PanelRestartReason.DATABASE_MOVE));
        if (trust.offersUpdates()) inputs.updates(updates::prepareAsync, updates.restartWith(restarts));
        return inputs.build().toMap();
    }

    private static void requireStillWanted(CompletableFuture<EmbeddedServerHandle> started) {
        if (started.isCancelled()) throw new CancellationException("The built-in panel start was cancelled");
    }

    private void requireSupportedJava() {
        if (JavaRuntime.currentFeatureVersion() < BuildContract.MIN_JAVA) {
            throw EmbeddedServerException.host("The built-in panel needs Java " + BuildContract.MIN_JAVA
                    + " or newer. Update Java or use mode: remote.", null);
        }
    }

    private void warnOnSmallHeap() {
        long maxHeap = Runtime.getRuntime().maxMemory();
        if (maxHeap >= RECOMMENDED_MAX_HEAP_BYTES) return;
        logger.warning("This server has a maximum heap of " + maxHeap / BYTES_PER_MEBIBYTE
                + " MiB. The built-in panel shares it, so give the server at least 2 GiB (for example -Xmx2G).");
    }

    @SuppressWarnings("unchecked")
    private static Function<Map<String, Object>, AutoCloseable> entrypoint(ClassLoader classLoader)
            throws ReflectiveOperationException {
        Class<?> type = Class.forName(ENTRYPOINT_CLASS, true, classLoader);
        Object instance = type.getConstructor().newInstance();
        if (!(instance instanceof Function)) {
            throw new EmbeddedServerException(ENTRYPOINT_CLASS + " is not a valid embedded entrypoint.");
        }
        return (Function<Map<String, Object>, AutoCloseable>) instance;
    }

    public static String newInternalApiKey() {
        byte[] key = new byte[INTERNAL_KEY_BYTES];
        new SecureRandom().nextBytes(key);
        return Hex.encode(key);
    }

    private EmbeddedServerException asStartupFailure(Throwable failure) {
        if (failure instanceof EmbeddedServerException) return (EmbeddedServerException) failure;
        return new EmbeddedServerException("The built-in panel failed to start: " + Throwables.describe(failure)
                + ". Details are in " + paths.serverLog() + ".", failure);
    }
}
