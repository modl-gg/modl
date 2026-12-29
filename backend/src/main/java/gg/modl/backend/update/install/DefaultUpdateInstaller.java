package gg.modl.backend.update.install;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceLease;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.update.release.SignedRelease;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class DefaultUpdateInstaller implements UpdateInstaller {
    static final Duration RESTART_DELAY = Duration.ofSeconds(2);

    private final Optional<UpdateHost> host;
    private final UpdateStager stager;
    private final MaintenanceOperations maintenance;
    private final Duration restartDelay;
    private final InstallProgress progress = new InstallProgress();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "modl-update-installer");
        thread.setDaemon(true);
        return thread;
    });

    public DefaultUpdateInstaller(Optional<UpdateHost> host, UpdateStager stager, MaintenanceOperations maintenance) {
        this(host, stager, maintenance, RESTART_DELAY);
    }

    DefaultUpdateInstaller(Optional<UpdateHost> host, UpdateStager stager, MaintenanceOperations maintenance, Duration restartDelay) {
        this.host = host;
        this.stager = stager;
        this.maintenance = maintenance;
        this.restartDelay = restartDelay;
    }

    @Override
    public InstallState state() {
        return progress.current();
    }

    @Override
    public void install(InstallCommand command) {
        UpdateHost target = host.orElseThrow(() -> new IllegalStateException("This installation cannot install updates"));
        MaintenanceLease lease = maintenance.acquire(MaintenanceKind.UPDATE);
        try {
            stager.requireNoUnfinishedUpdate();
            if (!progress.begin(command.release().version().toString())) {
                throw new ConflictException("An update is already being installed", UpdateErrors.IN_PROGRESS);
            }
            worker.execute(() -> run(command, target, lease));
        } catch (UnfinishedUpdateException e) {
            lease.close();
            throw new ConflictException(e.reason(), e.code());
        } catch (RuntimeException e) {
            lease.close();
            throw e;
        }
    }

    @Override
    public CompletableFuture<Void> prepare(SignedRelease release) {
        CompletableFuture<Void> prepared = new CompletableFuture<>();
        worker.execute(() -> {
            try {
                stager.fetch(release);
                prepared.complete(null);
            } catch (InstallFailedException | RuntimeException e) {
                log.warn("modl {} could not be prepared: {}", release.version(), e.getMessage(), e);
                prepared.completeExceptionally(e);
            }
        });
        return prepared;
    }

    private void run(InstallCommand command, UpdateHost target, MaintenanceLease lease) {
        SignedRelease release = command.release();
        boolean restarting = false;
        try {
            stager.stage(release, command.requestedBy(), target, progress);
            progress.stage(InstallStage.RESTARTING);
            Thread.sleep(restartDelay);
            target.restart();
            restarting = true;
        } catch (InstallFailedException e) {
            log.warn("The update to modl {} failed: {}", release.version(), e.getMessage(), e);
            progress.failed(e.problem());
        } catch (UnfinishedUpdateException e) {
            log.warn("The update to modl {} was not started: {}", release.version(), e.reason());
            progress.failed(InstallProblem.INTERNAL);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            progress.failed(InstallProblem.INTERNAL);
        } catch (RuntimeException e) {
            log.warn("The update to modl {} failed", release.version(), e);
            progress.failed(InstallProblem.INTERNAL);
        } finally {
            if (!restarting) {
                lease.close();
            }
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
