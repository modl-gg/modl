package gg.modl.minecraft.core.sync;

import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.chat.ChatCommandLogService;
import gg.modl.minecraft.core.chat.ChatInputManager;
import gg.modl.minecraft.core.connection.BackendReachability;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.staff.Staff2faService;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.staff.StaffPermissionService;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

@Value
@Builder
public class SyncServiceContext {
    Platform platform;
    HttpClientHolder httpClientHolder;
    Cache cache;
    PluginLogger logger;
    LocaleManager localeManager;
    PanelUrl panelUrl;
    @Nullable String serverInstanceId;
    @Nullable String targetCommand;
    boolean debugMode;
    Staff2faService staff2faService;
    ChatCommandLogService chatCommandLogService;
    PunishmentMessageService punishmentMessageService;
    StaffPermissionService staffPermissionService;
    StaffAudiences staffAudiences;
    ChatInputManager chatInputManager;
    @Builder.Default Supplier<@Nullable ReplayService> replays = () -> null;
    @Builder.Default BackendReachability reachability = BackendReachability.UNOBSERVED;
}
