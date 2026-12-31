package gg.modl.minecraft.core.sync;

import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

final class AppealCodeMessages {
    private final Platform platform;
    private final PunishmentMessageService punishmentMessages;
    private final Supplier<@Nullable ReplayService> replays;
    private final PluginLogger logger;

    AppealCodeMessages(Platform platform, PunishmentMessageService punishmentMessages,
                       Supplier<@Nullable ReplayService> replays, PluginLogger logger) {
        this.platform = platform;
        this.punishmentMessages = punishmentMessages;
        this.replays = replays;
        this.logger = logger;
    }

    void tellAfterJoin(ScheduledExecutorService scheduler, UUID player, List<WaitingAppealCode> codes) {
        if (codes.isEmpty()) return;
        Scheduling.after(scheduler, () -> tell(player, codes),
                NotificationService.NOTIFICATION_INITIAL_DELAY_MS, TimeUnit.MILLISECONDS, logger);
    }

    void tell(UUID player, List<WaitingAppealCode> codes) {
        platform.runOnMainThread(() -> {
            if (!platform.isOnline(player)) return;
            ReplayService replayService = replays.get();
            for (WaitingAppealCode code : codes) {
                if (replayService != null) replayService.keepOutOfReplays(code.getCode());
                platform.sendMessage(player, punishmentMessages.appealCode(code));
            }
        });
    }
}
