package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.staff.StaffPermissionService;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

class RefreshCoordinator {
    static final long FIRST_RETRY_SECONDS = 15, MAX_RETRY_SECONDS = TimeUnit.MINUTES.toSeconds(5);

    interface RetryScheduler {
        boolean schedule(Runnable task, long delaySeconds);
    }

    private final StaffPermissionService staffPermissionService;
    private final HttpClientHolder httpClientHolder;
    private final RetryScheduler retryScheduler;
    private final PluginLogger logger;
    private final boolean debugMode;
    private final List<SyncService.PunishmentTypesRefreshListener> punishmentTypesListeners = new CopyOnWriteArrayList<>();
    private final AtomicLong punishmentTypesRequested = new AtomicLong();
    private final Object punishmentTypesApplyLock = new Object();
    private long appliedPunishmentTypesGeneration;
    private final Refresh staffPermissions;
    private final Refresh punishmentTypes;

    RefreshCoordinator(StaffPermissionService staffPermissionService, HttpClientHolder httpClientHolder,
                       RetryScheduler retryScheduler, PluginLogger logger, boolean debugMode) {
        this.staffPermissionService = staffPermissionService;
        this.httpClientHolder = httpClientHolder;
        this.retryScheduler = retryScheduler;
        this.logger = logger;
        this.debugMode = debugMode;
        this.staffPermissions = new Refresh("Staff permissions", this::loadStaffPermissions);
        this.punishmentTypes = new Refresh("Punishment types", this::loadPunishmentTypes);
    }

    void addPunishmentTypesListener(SyncService.PunishmentTypesRefreshListener listener) {
        punishmentTypesListeners.add(listener);
    }

    void onSyncTimestamps(@Nullable Long staffPermissionsUpdatedAt, @Nullable Long punishmentTypesUpdatedAt) {
        staffPermissions.onTimestamp(staffPermissionsUpdatedAt);
        punishmentTypes.onTimestamp(punishmentTypesUpdatedAt);
    }

    void refreshStaffPermissions() {
        staffPermissions.run(null);
    }

    void refreshPunishmentTypes() {
        punishmentTypes.run(null);
    }

    private CompletableFuture<Boolean> loadStaffPermissions() {
        return staffPermissionService.reload();
    }

    private CompletableFuture<Boolean> loadPunishmentTypes() {
        long generation = punishmentTypesRequested.incrementAndGet();
        return httpClientHolder.getClient().getPunishmentTypes().thenApply(response -> {
            if (!response.isSuccess()) {
                logger.warning("Failed to refresh punishment types: status " + response.getStatus());
                return false;
            }
            applyPunishmentTypes(generation, response.getData());
            return true;
        }).exceptionally(throwable -> {
            Throwable cause = throwable.getCause();
            if (cause instanceof PanelUnavailableException) logger.warning("Failed to refresh punishment types: Panel temporarily unavailable");
            else logger.warning("Failed to refresh punishment types: " + throwable.getMessage());
            return false;
        });
    }

    private void applyPunishmentTypes(long generation, List<PunishmentTypesResponse.PunishmentTypeData> types) {
        synchronized (punishmentTypesApplyLock) {
            if (generation <= appliedPunishmentTypesGeneration) {
                if (debugMode) logger.info("Punishment types response " + generation + " superseded by " + appliedPunishmentTypesGeneration);
                return;
            }
            appliedPunishmentTypesGeneration = generation;
            for (SyncService.PunishmentTypesRefreshListener listener : punishmentTypesListeners) {
                try {
                    listener.onPunishmentTypesRefreshed(types);
                } catch (Exception e) {
                    logger.warning("Error notifying punishment types listener: " + e.getMessage());
                }
            }
        }
        if (debugMode) logger.info("Punishment types refreshed: " + types.size() + " types");
    }

    private final class Refresh {
        private final String label;
        private final Supplier<CompletableFuture<Boolean>> load;
        private final AtomicBoolean retryScheduled = new AtomicBoolean();
        private volatile @Nullable Long lastKnownTimestamp;
        private volatile @Nullable Long inFlightTimestamp;
        private volatile @Nullable Long retryTimestamp;
        private volatile long retryDelaySeconds = FIRST_RETRY_SECONDS;

        private Refresh(String label, Supplier<CompletableFuture<Boolean>> load) {
            this.label = label;
            this.load = load;
        }

        void onTimestamp(@Nullable Long timestamp) {
            if (timestamp == null || timestamp.equals(lastKnownTimestamp) || timestamp.equals(inFlightTimestamp)) return;
            if (debugMode) logger.info(label + " changed (timestamp: " + timestamp + "), refreshing...");
            run(timestamp);
        }

        void run(@Nullable Long timestamp) {
            if (timestamp != null) inFlightTimestamp = timestamp;
            start().whenComplete((applied, failure) -> {
                if (timestamp != null && timestamp.equals(inFlightTimestamp)) inFlightTimestamp = null;
                if (failure == null && Boolean.TRUE.equals(applied)) succeeded(timestamp);
                else failed(timestamp);
            }).exceptionally(alreadyHandled -> null);
        }

        private CompletableFuture<Boolean> start() {
            try {
                return load.get();
            } catch (RuntimeException notConnected) {
                logger.warning(label + " refresh could not start: " + notConnected.getMessage());
                return CompletableFuture.completedFuture(false);
            }
        }

        private void succeeded(@Nullable Long timestamp) {
            if (timestamp != null) lastKnownTimestamp = timestamp;
            retryDelaySeconds = FIRST_RETRY_SECONDS;
        }

        private void failed(@Nullable Long timestamp) {
            if (timestamp != null) retryTimestamp = timestamp;
            if (!retryScheduled.compareAndSet(false, true)) return;
            long delay = retryDelaySeconds;
            retryDelaySeconds = Math.min(delay * 2, MAX_RETRY_SECONDS);
            if (!retryScheduler.schedule(this::retry, delay)) retryScheduled.set(false);
        }

        private void retry() {
            retryScheduled.set(false);
            Long timestamp = retryTimestamp;
            retryTimestamp = null;
            run(timestamp);
        }
    }
}
