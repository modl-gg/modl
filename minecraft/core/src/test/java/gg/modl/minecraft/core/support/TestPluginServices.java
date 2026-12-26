package gg.modl.minecraft.core.support;

import java.util.logging.Logger;
import java.util.concurrent.CompletableFuture;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureLimiter;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.evidence.EvidenceCaptureCoordinator;
import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.config.ConfigurationReload;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.staff.action.StaffActionGate;

public final class TestPluginServices {
    public static final EvidenceCaptureCoordinator EVIDENCE = new EvidenceCaptureCoordinator(
            (ticketId, kind, mediaIds) -> CompletableFuture.completedFuture(null), PluginLogger.fromJul(Logger.getLogger("modl-test")));

    private TestPluginServices() {}

    public static PluginServices install(Cache cache, LocaleManager localeManager) {
        return install(cache, localeManager, runningGate(cache, localeManager), null);
    }

    public static PluginServices install(Cache cache, LocaleManager localeManager, StaffActionGate gate,
                                         ChatInputManager chatInput) {
        PluginServices services = new PluginServices(
                cache, localeManager, null, gate, null, chatInput, null, null, new PunishmentTypeCacheManager(),
                PanelUrl.of("https://panel.example.com"),
                null, new ConfigurationReload(Runnable::run, localeManager, () -> { }, () -> { }), EVIDENCE,
                new VoiceCaptureLimiter(System::currentTimeMillis));
        PluginServices.install(services);
        return services;
    }

    public static StaffActionGate runningGate(Cache cache, LocaleManager localeManager) {
        return new StaffActionGate(() -> CoreState.RUNNING, cache, localeManager, null, new CommandOriginPolicy(CommandSourceSettings.NONE));
    }

    public static PluginServices install(Cache cache) {
        return install(cache, new LocaleManager());
    }
}
