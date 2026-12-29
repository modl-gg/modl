package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.embedded.payload.DownloadProgress;
import gg.modl.minecraft.core.embedded.payload.InstalledPayload;
import gg.modl.minecraft.core.embedded.payload.LibraryRetention;
import gg.modl.minecraft.core.embedded.payload.VerifiedArchive;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.host.HostLocks;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

public final class EmbeddedUpdateSupervisor {
    static final String THREAD_NAME = "modl-embedded-update";

    private final ReleaseArtifacts artifacts;
    private final StartJournal journal;
    private final LongSupplier nanoClock;
    private final PluginLogger logger;
    private final ThreadPoolExecutor executor;
    private final BooleanSupplier stopping = this::stopped;
    private volatile boolean stopped;
    private final AtomicInteger preparing = new AtomicInteger();

    public EmbeddedUpdateSupervisor(ReleaseArtifacts artifacts, StartJournal journal, LongSupplier nanoClock, PluginLogger logger) {
        this.artifacts = artifacts;
        this.journal = journal;
        this.nanoClock = nanoClock;
        this.logger = logger;
        this.executor = hostThread(EmbeddedUpdateSupervisor.class.getClassLoader());
    }

    public void shutdown() {
        stopped = true;
        executor.shutdownNow();
    }

    CompletionStage<Void> prepareAsync(String version) {
        CompletableFuture<Void> prepared = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                try {
                    prepare(version);
                    prepared.complete(null);
                } catch (IOException | RuntimeException | LinkageError failure) {
                    prepared.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException stoppingNow) {
            prepared.completeExceptionally(new IOException("The plugin is stopping", stoppingNow));
        }
        return prepared;
    }

    boolean preparing() {
        return preparing.get() > 0;
    }

    Runnable restartWith(PanelRestarts restarts) {
        return () -> {
            try {
                executor.execute(() -> restartIfStaged(restarts));
            } catch (RejectedExecutionException stoppingNow) {
                logger.debug("The update restart was not started because the plugin is stopping: " + stoppingNow);
            }
        };
    }

    void prepare(String versionText) throws IOException {
        ReleaseVersion host = artifacts.pin().version();
        ReleaseVersion target = ReleaseVersion.tryParse(versionText);
        if (target == null || !target.isNewerThan(host)) {
            throw new IOException("modl " + versionText + " is not a newer patch release of modl " + host.compatibleVersions()
                    + ". Replace the modl plugin jar instead.");
        }
        InstalledPayload installed = whileHolding(target, () -> {
            SignedRelease release = artifacts.signedRelease(target, false, stopping);
            UpdateEligibility eligibility = EmbeddedEligibility.decide(release, host, journal.running(host),
                    artifacts.trust().keys().keyIds());
            if (!eligibility.installable()) throw new IOException(EmbeddedEligibility.refusal(eligibility, target, host));
            try (VerifiedArchive archive = artifacts.release(release, stopping)) {
                return install(archive, stopping);
            }
        });
        logger.info("Prepared modl " + installed.getVersion() + ". The built-in panel restarts to finish the update.");
    }

    void fetch(ReleaseVersion target, BooleanSupplier cancelled) throws IOException {
        BooleanSupplier stoppingOrCancelled = () -> stopped || cancelled.getAsBoolean();
        whileHolding(target, () -> {
            SignedRelease release = artifacts.signedRelease(target, false, stoppingOrCancelled);
            try (VerifiedArchive archive = artifacts.release(release, stoppingOrCancelled)) {
                if (archive.payload().hasReadableIndex()) {
                    install(archive, stoppingOrCancelled);
                } else {
                    logger.debug("modl " + target + " lists its libraries in a later format, so its first start downloads them");
                }
            }
            return target;
        });
    }

    private InstalledPayload install(VerifiedArchive archive, BooleanSupplier cancelled) throws IOException {
        return archive.payload().install(new DownloadProgress(logger, nanoClock, () -> { }), cancelled, LibraryRetention.KEEP_OTHERS);
    }

    private <T> T whileHolding(ReleaseVersion target, Preparation<T> preparation) throws IOException {
        Path versionDirectory = artifacts.versionDirectory(target);
        HostLocks.markHeld(versionDirectory);
        preparing.incrementAndGet();
        try {
            return preparation.run();
        } finally {
            preparing.decrementAndGet();
            HostLocks.releaseHeld(versionDirectory);
        }
    }

    private void restartIfStaged(PanelRestarts restarts) {
        if (stopped) return;
        try {
            if (!journal.hasStagedUpdate()) {
                logger.warning("The built-in panel asked to restart for an update, but no staged update was found.");
                return;
            }
        } catch (IOException unreadable) {
            logger.warning("The staged update could not be read: " + unreadable.getMessage()
                    + ". Restart the Minecraft server to finish or roll back the update.");
            return;
        }
        restarts.request(PanelRestartReason.UPDATE);
    }

    private boolean stopped() {
        return stopped;
    }

    private static ThreadPoolExecutor hostThread(ClassLoader pluginLoader) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
                runnable -> {
                    Thread thread = new Thread(runnable, THREAD_NAME);
                    thread.setDaemon(true);
                    thread.setContextClassLoader(pluginLoader);
                    return thread;
                });
        executor.prestartAllCoreThreads();
        return executor;
    }

    @FunctionalInterface
    private interface Preparation<T> {
        T run() throws IOException;
    }
}
