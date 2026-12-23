package gg.modl.minecraft.core;

import gg.modl.minecraft.api.PunishmentTypeClassifiers;
import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.StaffPermissionsResponse;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.sync.SyncService;
import gg.modl.minecraft.core.service.sync.SyncServiceContext;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginLoaderServerStateTest {
    private static final int NAME_BAN_ORDINAL = 9;

    @TempDir
    Path dataDirectory;

    private final CountingClient client = new CountingClient();

    @Test
    void connectingFetchesThePunishmentTypesAndTheStaffPermissionsOnce() {
        withLoadedServerState(loader -> {
            assertEquals(1, client.punishmentTypeRequests.get());
            assertEquals(1, client.staffPermissionRequests.get());
        });
    }

    @Test
    void customBanTypesAreClassifiedWithPunish() {
        withLoadedServerState(loader -> assertTrue(PunishmentTypeClassifiers.active().isBan(NAME_BAN_ORDINAL)));
    }

    @Test
    void customBanTypesAreClassifiedWhenPunishIsDisabled() throws IOException {
        TempConfigs.write(dataDirectory.resolve("config.yml"), "commands:", "  punish: \"\"");

        withLoadedServerState(loader -> {
            assertFalse(loader.getLamp().registry().commands().stream()
                    .anyMatch(command -> "punish".equals(command.firstNode().name())));
            assertTrue(PunishmentTypeClassifiers.active().isBan(NAME_BAN_ORDINAL));
        });
    }

    private void withLoadedServerState(Consumer<PluginLoader> assertions) {
        FakePlatform platform = new FakePlatform();
        PluginLoader loader = PluginLoader.create(platform, dataDirectory, new ChatMessageCache(), () -> CoreState.RUNNING,
                new LoadedDriverLibraries(), false, false);
        try {
            loader.getHttpClientHolder().connect(client);
            loader.loadServerState(syncService(platform, loader));
            assertions.accept(loader);
        } finally {
            loader.shutdown();
        }
    }

    private static SyncService syncService(FakePlatform platform, PluginLoader loader) {
        return new SyncService(SyncServiceContext.builder()
                .platform(platform)
                .httpClientHolder(loader.getHttpClientHolder())
                .cache(loader.getCache())
                .logger(loader.getLogger())
                .localeManager(loader.getLocaleManager())
                .panelUrl(loader.getPanelUrl())
                .staff2faService(loader.getStaff2faService())
                .chatCommandLogService(loader.getChatCommandLogService())
                .punishmentMessageService(loader.getPunishmentMessageService())
                .staffPermissionService(loader.getStaffPermissionService())
                .staffAudiences(loader.getStaffAudiences())
                .chatInputManager(loader.getPluginServices().getChatInputManager())
                .build());
    }

    private static final class CountingClient extends FakeModlHttpClient {
        private final AtomicInteger punishmentTypeRequests = new AtomicInteger();
        private final AtomicInteger staffPermissionRequests = new AtomicInteger();

        @Override
        public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
            punishmentTypeRequests.incrementAndGet();
            PunishmentTypesResponse.PunishmentTypeData nameBan = new PunishmentTypesResponse.PunishmentTypeData(
                    "Name Ban", "BAN", "", "", null, null, null, null, null, null, null, true,
                    NAME_BAN_ORDINAL, NAME_BAN_ORDINAL, true, VoiceScope.UNKNOWN);
            return CompletableFuture.completedFuture(
                    new PunishmentTypesResponse(Collections.singletonList(nameBan), 200));
        }

        @Override
        public CompletableFuture<StaffPermissionsResponse> getStaffPermissions() {
            staffPermissionRequests.incrementAndGet();
            return CompletableFuture.completedFuture(new StaffPermissionsResponse(
                    new StaffPermissionsResponse.StaffData(Collections.emptyList()), 200));
        }
    }
}
