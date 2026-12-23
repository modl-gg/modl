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

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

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

    public void setPrivateMessages(PrivateMessageCommands commands, Function<String, Collection<String>> platformNames,
                                   CredentialCommandRedactor credentials) {
        Map<Integer, CommandMatcher> matchers = new TreeMap<>();
        for (Map.Entry<Integer, List<String>> group : commands.commandsByTextWord().entrySet()) {
            matchers.put(group.getKey(), CommandMatcher.of(group.getValue(), platformNames));
        }
        this.privateMessages = new PrivateMessages(matchers, Objects.requireNonNull(credentials, "credentials"));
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
        private static final PrivateMessages NONE = new PrivateMessages(Collections.<Integer, CommandMatcher>emptyMap(),
                CredentialCommandRedactor.builtIn());

        private final Map<Integer, CommandMatcher> matchersByTextWord;
        private final CredentialCommandRedactor credentials;

        private PrivateMessages(Map<Integer, CommandMatcher> matchersByTextWord, CredentialCommandRedactor credentials) {
            this.matchersByTextWord = matchersByTextWord;
            this.credentials = credentials;
        }

        private @Nullable String textOf(String commandLine) {
            if (matchersByTextWord.isEmpty() || !credentials.redact(commandLine).equals(commandLine)) return null;
            for (Map.Entry<Integer, CommandMatcher> group : matchersByTextWord.entrySet()) {
                if (group.getValue().matches(commandLine)) return wordsFrom(commandLine, group.getKey());
            }
            return null;
        }

        private static @Nullable String wordsFrom(String commandLine, int textWord) {
            String trimmed = commandLine.trim();
            String[] parts = (trimmed.startsWith("/") ? trimmed.substring(1) : trimmed).split("\\s+", textWord + 1);
            return parts.length > textWord && !parts[textWord].isEmpty() ? parts[textWord] : null;
        }
    }
}
