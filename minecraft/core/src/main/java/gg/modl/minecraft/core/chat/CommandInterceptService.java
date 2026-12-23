package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.redaction.CredentialCommandRedactor;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

public final class CommandInterceptService {
    public enum CommandResult { ALLOWED, BLOCKED_FROZEN, BLOCKED_MUTED, BLOCKED_BY_RULES }

    private final Cache cache;
    private final ModerationSessionService moderation;
    private final LocaleManager localeManager;
    private final PunishmentMessageService punishmentMessageService;
    private final LiveChatRules liveRules;
    private volatile CommandMatcher mutedCommands;
    private volatile PrivateMessages privateMessages = PrivateMessages.NONE;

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

    public void setPrivateMessages(CommandMatcher commands, CredentialCommandRedactor credentials) {
        this.privateMessages = new PrivateMessages(Objects.requireNonNull(commands, "commands"),
                Objects.requireNonNull(credentials, "credentials"));
    }

    public CommandResult check(UUID uuid, String commandLine) {
        if (moderation.isFrozen(uuid)) return CommandResult.BLOCKED_FROZEN;

        CachedProfile profile = cache.getPlayerProfile(uuid);
        if (profile != null && profile.mutes().isChatMuted() && mutedCommands.matches(commandLine)) {
            return CommandResult.BLOCKED_MUTED;
        }
        String privateMessage = privateMessages.textOf(commandLine);
        if (privateMessage != null && !PermissionUtil.isStaff(uuid, cache) && liveRules.evaluate(uuid, privateMessage).blocks()) {
            return CommandResult.BLOCKED_BY_RULES;
        }
        return CommandResult.ALLOWED;
    }

    public ChatText getBlockMessage(CommandResult result, UUID uuid) {
        switch (result) {
            case BLOCKED_FROZEN:
                return localeManager.text("freeze.command_blocked");
            case BLOCKED_MUTED:
                CachedProfile profile = cache.getPlayerProfile(uuid);
                return punishmentMessageService.getMuteMessage(profile != null ? profile.mutes().chat() : null);
            case BLOCKED_BY_RULES:
                return localeManager.text("live.blocked");
            default:
                throw new IllegalArgumentException("An allowed command has no block message");
        }
    }

    private static final class PrivateMessages {
        private static final PrivateMessages NONE = new PrivateMessages(CommandMatcher.none(), CredentialCommandRedactor.builtIn());
        private static final int TEXT_ARGUMENT = 2;

        private final CommandMatcher commands;
        private final CredentialCommandRedactor credentials;

        private PrivateMessages(CommandMatcher commands, CredentialCommandRedactor credentials) {
            this.commands = commands;
            this.credentials = credentials;
        }

        private @Nullable String textOf(String commandLine) {
            if (!credentials.redact(commandLine).equals(commandLine) || !commands.matches(commandLine)) return null;
            String trimmed = commandLine.trim();
            String[] parts = (trimmed.startsWith("/") ? trimmed.substring(1) : trimmed).split("\\s+", TEXT_ARGUMENT + 1);
            return parts.length > TEXT_ARGUMENT && !parts[TEXT_ARGUMENT].isEmpty() ? parts[TEXT_ARGUMENT] : null;
        }
    }
}
