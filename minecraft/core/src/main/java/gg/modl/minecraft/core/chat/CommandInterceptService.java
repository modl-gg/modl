package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.text.ChatText;

import java.util.Objects;
import java.util.UUID;

public final class CommandInterceptService {
    public enum CommandResult {
        ALLOWED, WARNED_BY_RULES, BLOCKED_FROZEN, BLOCKED_WHILE_CONNECTING, BLOCKED_MUTED, BLOCKED_BY_RULES;

        public boolean blocks() {
            return this != ALLOWED && this != WARNED_BY_RULES;
        }

        public boolean hasNotice() {
            return this != ALLOWED;
        }
    }

    private final Cache cache;
    private final ModerationSessionService moderation;
    private final LocaleManager localeManager;
    private final PunishmentMessageService punishmentMessageService;
    private final LiveChatRules liveRules;
    private volatile CommandMatcher mutedCommands;
    private volatile PrivateMessageMatcher privateMessages = PrivateMessageMatcher.NONE;

    public CommandInterceptService(Cache cache, ModerationSessionService moderation, LocaleManager localeManager,
                                   PunishmentMessageService punishmentMessageService, CommandMatcher mutedCommands,
                                   LiveChatRules liveRules) {
        this.liveRules = liveRules;
        this.cache = cache;
        this.moderation = moderation;
        this.localeManager = localeManager;
        this.punishmentMessageService = punishmentMessageService;
        this.mutedCommands = Objects.requireNonNull(mutedCommands, "mutedCommands");
    }

    public void setMutedCommands(CommandMatcher mutedCommands) {
        this.mutedCommands = Objects.requireNonNull(mutedCommands, "mutedCommands");
    }

    public void setPrivateMessages(PrivateMessageMatcher privateMessages) {
        this.privateMessages = Objects.requireNonNull(privateMessages, "privateMessages");
    }

    public CommandResult check(UUID uuid, String commandLine) {
        if (moderation.isFrozen(uuid)) return CommandResult.BLOCKED_FROZEN;

        if (mutedCommands.matches(commandLine)) {
            CachedProfile profile = cache.getPlayerProfile(uuid);
            if (profile == null || !profile.mutes().isKnown()) return CommandResult.BLOCKED_WHILE_CONNECTING;
            if (profile.mutes().isChatMuted()) return CommandResult.BLOCKED_MUTED;
        }
        return checkPrivateMessage(uuid, commandLine);
    }

    private CommandResult checkPrivateMessage(UUID uuid, String commandLine) {
        String text = privateMessages.textOf(commandLine);
        if (text == null || PermissionUtil.isStaff(uuid, cache)) return CommandResult.ALLOWED;

        LiveChatRules.Outcome outcome = liveRules.evaluate(uuid, text);
        if (outcome.blocks()) return CommandResult.BLOCKED_BY_RULES;
        return outcome.warns() ? CommandResult.WARNED_BY_RULES : CommandResult.ALLOWED;
    }

    public ChatText getNotice(CommandResult result, UUID uuid) {
        switch (result) {
            case BLOCKED_FROZEN:
                return localeManager.text("server_features.freeze.no_commands");
            case BLOCKED_WHILE_CONNECTING:
                return localeManager.text("api_errors.connection_failed");
            case BLOCKED_MUTED:
                CachedProfile profile = cache.getPlayerProfile(uuid);
                return punishmentMessageService.getMuteMessage(profile != null ? profile.mutes().chat() : null);
            case BLOCKED_BY_RULES:
                return localeManager.text("live.blocked");
            case WARNED_BY_RULES:
                return localeManager.text("live.warned");
            default:
                throw new IllegalArgumentException("An allowed command has no notice");
        }
    }
}
