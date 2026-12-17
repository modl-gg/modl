package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.impl.commands.staff.ModlReloadCommand;
import gg.modl.minecraft.core.staff.action.StaffRequirement;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import revxrsal.commands.annotation.list.AnnotationList;
import revxrsal.commands.command.CommandActor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ConfigurationReloadTest {
    private final MapLocaleManager locale = new MapLocaleManager()
            .put("general.reloading", "Reloading...")
            .put("general.reload_success", "Reload complete.")
            .put("general.reload_error", "Error reloading: {error}")
            .put("menus.common.action_failed", "That did not work; try again in a moment.")
            .put("messages.unknown_error", "Unknown error");
    private final Cache cache = mock(Cache.class);
    private final List<String> replies = new ArrayList<>();

    @Test
    void theCommandAndTheSettingsMenuNeedTheSameRequirement() throws Exception {
        AnnotationList command = AnnotationList.create(ModlReloadCommand.class.getMethod("reload", CommandActor.class));

        assertEquals(StaffRequirements.RELOAD_CONFIGURATION, StaffRequirement.fromAnnotations(command));
    }

    @Test
    void aReloadRefreshesTheLocaleThePunishmentTypesAndTheRuntimeConfiguration() {
        AtomicInteger runtimeReloads = new AtomicInteger();

        new ConfigurationReload(Runnable::run, locale, cache, runtimeReloads::incrementAndGet).reload(text -> replies.add(text.legacyText())).join();

        verify(cache).clearPunishmentTypes();
        assertEquals(1, runtimeReloads.get());
        assertEquals(List.of("Reloading...", "Reload complete."), replies);
    }

    @Test
    void aFailedReloadIsReportedWithItsReason() {
        new ConfigurationReload(Runnable::run, locale, cache, () -> {
            throw new IllegalStateException("bad yaml");
        }).reload(text -> replies.add(text.legacyText())).join();

        assertEquals(List.of("Reloading...", "Error reloading: bad yaml"), replies);
        verify(cache, never()).clearPunishmentTypes();
    }

    @Test
    void aBrokenMenuFileIsReportedWithItsNameAndPlace(@TempDir Path dataFolder) throws IOException {
        ConfigManager configs = new ConfigManager(dataFolder, new RecordingPluginLogger());
        TempConfigs.write(dataFolder.resolve("report_gui.yml"), "1:", "  enabled: true", "  : [broken");

        new ConfigurationReload(Runnable::run, locale, cache, configs::reloadAll).reload(text -> replies.add(text.legacyText())).join();

        assertEquals("Reloading...", replies.get(0));
        assertTrue(replies.get(1).matches("Error reloading: report_gui\\.yml: not valid YAML at line 3, column \\d+ \\(.+\\)"),
                replies.get(1));
    }

    @Test
    void theFilesAreReadOnTheSuppliedExecutorAndNotOnTheCallingThread() {
        List<Runnable> queued = new ArrayList<>();
        AtomicInteger runtimeReloads = new AtomicInteger();

        CompletableFuture<Void> reloaded = new ConfigurationReload(queued::add, locale, cache,
                runtimeReloads::incrementAndGet).reload(text -> replies.add(text.legacyText()));

        assertFalse(reloaded.isDone());
        assertEquals(0, runtimeReloads.get());
        assertEquals(List.of("Reloading..."), replies);

        queued.forEach(Runnable::run);

        assertTrue(reloaded.isDone());
        assertEquals(1, runtimeReloads.get());
        assertEquals(List.of("Reloading...", "Reload complete."), replies);
    }

    @Test
    void aBusyExecutorAsksTheStaffMemberToTryAgainWithoutInternals() {
        Executor saturated = task -> {
            throw new RejectedExecutionException("Task java.util.concurrent.CompletableFuture$AsyncRun@1b2c rejected"
                    + " from java.util.concurrent.ThreadPoolExecutor@3f[Running, pool size = 4]");
        };

        new ConfigurationReload(saturated, locale, cache, () -> { }).reload(text -> replies.add(text.legacyText())).join();

        assertEquals(List.of("Reloading...", "That did not work; try again in a moment."), replies);
        assertFalse(replies.get(1).contains("java."));
    }

    @Test
    void anInternalFailureIsNotShownInChat() {
        new ConfigurationReload(Runnable::run, locale, cache, () -> {
            throw new IllegalStateException(new NullPointerException("java.lang.String.length() on null"));
        }).reload(text -> replies.add(text.legacyText())).join();

        assertEquals(List.of("Reloading...", "Error reloading: Unknown error"), replies);
    }
}
