package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.StaffPermissionsResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.StaffPermissionService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.util.Java8Collections;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefreshCoordinatorTest {
    private static final int OK = 200, UNAVAILABLE = 503;

    private final Backend backend = new Backend();
    private final List<Long> retryDelays = new ArrayList<>();
    private final List<Runnable> retries = new ArrayList<>();
    private final RefreshCoordinator coordinator = coordinator();

    @Test
    void aFailedPermissionsFetchLeavesTheTimestampUnrecorded() {
        backend.staffAvailable = false;

        coordinator.onSyncTimestamps(1L, null);
        coordinator.onSyncTimestamps(1L, null);

        assertEquals(2, backend.staffFetches);
    }

    @Test
    void aSuccessfulPermissionsFetchRecordsTheTimestamp() {
        coordinator.onSyncTimestamps(1L, null);
        coordinator.onSyncTimestamps(1L, null);

        assertEquals(1, backend.staffFetches);
    }

    @Test
    void aFailedRealtimeRefreshSchedulesOneRetry() {
        backend.staffAvailable = false;

        coordinator.refreshStaffPermissions();
        coordinator.refreshStaffPermissions();

        assertEquals(Collections.singletonList(RefreshCoordinator.FIRST_RETRY_SECONDS), retryDelays);

        backend.staffAvailable = true;
        runRetries();

        assertEquals(3, backend.staffFetches);
        assertTrue(retries.isEmpty());
    }

    @Test
    void retriesBackOffWhileTheBackendKeepsFailing() {
        backend.staffAvailable = false;

        coordinator.refreshStaffPermissions();
        for (int i = 0; i < 6; i++) runRetries();

        assertEquals(RefreshCoordinator.FIRST_RETRY_SECONDS, (long) retryDelays.get(0));
        assertEquals(RefreshCoordinator.FIRST_RETRY_SECONDS * 2, (long) retryDelays.get(1));
        assertEquals(RefreshCoordinator.MAX_RETRY_SECONDS, (long) retryDelays.get(retryDelays.size() - 1));
    }

    @Test
    void aRetryThatSucceedsRecordsTheTimestampItWasFor() {
        backend.staffAvailable = false;
        coordinator.onSyncTimestamps(7L, null);

        backend.staffAvailable = true;
        runRetries();
        coordinator.onSyncTimestamps(7L, null);

        assertEquals(2, backend.staffFetches);
    }

    @Test
    void aRefusedPunishmentTypesFetchIsRetried() {
        backend.typesStatus = UNAVAILABLE;

        coordinator.onSyncTimestamps(null, 3L);
        coordinator.onSyncTimestamps(null, 3L);

        assertEquals(2, backend.typeFetches);
        assertEquals(1, retries.size());
    }

    @Test
    void anOlderPunishmentTypesResponseThatArrivesLastIsNotApplied() {
        List<List<PunishmentTypesResponse.PunishmentTypeData>> applied = new ArrayList<>();
        coordinator.addPunishmentTypesListener(applied::add);
        backend.holdTypeResponses = true;
        List<PunishmentTypesResponse.PunishmentTypeData> older = Collections.singletonList(type(6));
        List<PunishmentTypesResponse.PunishmentTypeData> newer = Collections.singletonList(type(7));

        coordinator.refreshPunishmentTypes();
        coordinator.onSyncTimestamps(null, 5L);
        backend.heldTypeResponses.get(1).complete(new PunishmentTypesResponse(newer, OK));
        backend.heldTypeResponses.get(0).complete(new PunishmentTypesResponse(older, OK));

        assertEquals(Collections.singletonList(newer), applied);
        assertTrue(retries.isEmpty());
    }

    @Test
    void punishmentTypesResponsesThatArriveInOrderAreAllApplied() {
        List<List<PunishmentTypesResponse.PunishmentTypeData>> applied = new ArrayList<>();
        coordinator.addPunishmentTypesListener(applied::add);
        backend.holdTypeResponses = true;
        List<PunishmentTypesResponse.PunishmentTypeData> first = Collections.singletonList(type(6));
        List<PunishmentTypesResponse.PunishmentTypeData> second = Collections.singletonList(type(7));

        coordinator.refreshPunishmentTypes();
        coordinator.refreshPunishmentTypes();
        backend.heldTypeResponses.get(0).complete(new PunishmentTypesResponse(first, OK));
        backend.heldTypeResponses.get(1).complete(new PunishmentTypesResponse(second, OK));

        assertEquals(Arrays.asList(first, second), applied);
    }

    @Test
    void aRefreshThatCannotStartIsRetried() {
        RefreshCoordinator disconnected = new RefreshCoordinator(
                new StaffPermissionService(new HttpClientHolder(), new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())),
                        new RecordingPluginLogger(), false, () -> {}),
                new HttpClientHolder(), this::schedule, new RecordingPluginLogger(), false);

        disconnected.refreshPunishmentTypes();

        assertEquals(1, retries.size());
    }

    private static PunishmentTypesResponse.PunishmentTypeData type(int ordinal) {
        return new PunishmentTypesResponse.PunishmentTypeData("Type " + ordinal, "GAMEPLAY", "", "", null, null, null,
                null, null, null, null, null, ordinal, ordinal, true, VoiceScope.UNKNOWN);
    }

    private void runRetries() {
        List<Runnable> due = new ArrayList<>(retries);
        retries.clear();
        due.forEach(Runnable::run);
    }

    private boolean schedule(Runnable task, long delaySeconds) {
        retries.add(task);
        retryDelays.add(delaySeconds);
        return true;
    }

    private RefreshCoordinator coordinator() {
        HttpClientHolder holder = TestHttpClients.connected(backend);
        StaffPermissionService permissions = new StaffPermissionService(holder,
                new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), new RecordingPluginLogger(), false, () -> {});
        return new RefreshCoordinator(permissions, holder, this::schedule, new RecordingPluginLogger(), false);
    }

    private static final class Backend extends FakeModlHttpClient {
        private boolean staffAvailable = true;
        private int typesStatus = OK;
        private int staffFetches;
        private int typeFetches;
        private boolean holdTypeResponses;
        private final List<CompletableFuture<PunishmentTypesResponse>> heldTypeResponses = new ArrayList<>();

        @Override
        public CompletableFuture<StaffPermissionsResponse> getStaffPermissions() {
            staffFetches++;
            if (!staffAvailable) return Java8Collections.failedFuture(new IllegalStateException("unavailable"));
            return CompletableFuture.completedFuture(new StaffPermissionsResponse(
                    new StaffPermissionsResponse.StaffData(Collections.emptyList()), OK));
        }

        @Override
        public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
            typeFetches++;
            if (holdTypeResponses) {
                CompletableFuture<PunishmentTypesResponse> held = new CompletableFuture<>();
                heldTypeResponses.add(held);
                return held;
            }
            return CompletableFuture.completedFuture(new PunishmentTypesResponse(Collections.emptyList(), typesStatus));
        }
    }
}
