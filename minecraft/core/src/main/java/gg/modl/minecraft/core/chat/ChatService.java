package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.service.ChatManagementService;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.service.NetworkChatInterceptService;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.StaffChatService.ChatMode;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.staff.action.StaffActionDenied;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.staff.action.StaffActors;
import gg.modl.minecraft.core.staff.action.StaffRequirements;

import gg.modl.minecraft.core.text.ChatText;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class ChatService {
    public enum Result {
        CANCELLED,
        ALLOWED
    }

    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final ChatMessageCache chatMessageCache;
    private final StaffChatService staffChatService;
    private final StaffChatConfig staffChatConfig;
    private final ChatManagementService chatManagementService;
    private final ModerationSessionService moderation;
    private final ChatCommandLogService chatCommandLogService;
    private final NetworkChatInterceptService networkChatInterceptService;
    private final PunishmentMessageService punishmentMessageService;
    private final StaffActionGate staffActionGate;
    private final ChatInputManager chatInput;
    private final LiveChatRules liveRules;

    public ChatService(Platform platform, Cache cache, LocaleManager localeManager, ChatMessageCache chatMessageCache,
                       StaffChatService staffChatService, StaffChatConfig staffChatConfig,
                       ChatManagementService chatManagementService, ModerationSessionService moderation,
                       ChatCommandLogService chatCommandLogService, NetworkChatInterceptService networkChatInterceptService,
                       PunishmentMessageService punishmentMessageService, StaffActionGate staffActionGate,
                       ChatInputManager chatInput, LiveChatRules liveRules) {
        this.platform = platform;
        this.cache = cache;
        this.localeManager = localeManager;
        this.chatMessageCache = chatMessageCache;
        this.staffChatService = staffChatService;
        this.staffChatConfig = staffChatConfig;
        this.chatManagementService = chatManagementService;
        this.moderation = moderation;
        this.chatCommandLogService = chatCommandLogService;
        this.networkChatInterceptService = networkChatInterceptService;
        this.punishmentMessageService = punishmentMessageService;
        this.staffActionGate = staffActionGate;
        this.chatInput = chatInput;
        this.liveRules = liveRules;
    }

    public Result handleChat(ChatSender sender, String message, boolean alreadyCancelled, Consumer<ChatText> sendMessage) {
        if (alreadyCancelled) return Result.CANCELLED;
        UUID senderUuid = sender.getUuid();
        String senderName = sender.getName();
        if (chatInput.handleChat(senderUuid, message)) return Result.CANCELLED;
        if (heldUntilLoaded(senderUuid, sendMessage)) return Result.CANCELLED;

        if (staffChatService.isInStaffChat(senderUuid)) {
            postFromStaffChatMode(senderUuid, senderName, message, sendMessage);
            return Result.CANCELLED;
        }

        boolean isStaff = PermissionUtil.isStaff(senderUuid, cache);
        if (isStaff && staffChatConfig.isEnabled() && staffChatConfig.isPrefixed(message)) {
            postWithPrefix(senderUuid, senderName, message, sendMessage);
            return Result.CANCELLED;
        }

        return gatePublicChat(senderUuid, senderName, message, isStaff, sendMessage);
    }

    public void sendLocalChat(UUID senderUuid, String senderName, String message, Consumer<ChatText> sendMessage) {
        if (heldUntilLoaded(senderUuid, sendMessage)) return;

        boolean isStaff = PermissionUtil.isStaff(senderUuid, cache);
        if (gatePublicChat(senderUuid, senderName, message, isStaff, sendMessage) == Result.CANCELLED) return;

        String serverName = platform.getPlayerServer(senderUuid);
        ChatText line = localeManager.text("staff_chat.local_message", mapOf("player", senderName, "message", message));
        for (AbstractPlayer recipient : platform.getOnlinePlayers()) {
            if (serverName.equals(platform.getPlayerServer(recipient.getUuid()))) {
                platform.sendMessage(recipient.getUuid(), line);
            }
        }
        record(senderUuid, senderName, message, serverName, liveRules.takeHeld(senderUuid, message));
    }

    private boolean heldUntilLoaded(UUID senderUuid, Consumer<ChatText> sendMessage) {
        CachedProfile profile = cache.getPlayerProfile(senderUuid);
        if (profile != null && profile.mutes().isKnown()) return false;
        sendMessage.accept(localeManager.text("api_errors.connection_failed"));
        return true;
    }

    private Result gatePublicChat(UUID senderUuid, String senderName, String message, boolean isStaff,
                                  Consumer<ChatText> sendMessage) {
        if (moderation.isFrozen(senderUuid)) {
            ChatText frozenChat = localeManager.text("freeze.frozen_chat", mapOf("player", senderName, "message", message));
            platform.staffBroadcast(frozenChat);
            sendMessage.accept(frozenChat);
            return Result.CANCELLED;
        }

        if (!chatManagementService.canSendMessage(senderUuid, isStaff)) {
            if (!chatManagementService.isChatEnabled()) {
                sendMessage.accept(localeManager.text("chat_management.chat_disabled"));
            } else {
                sendSlowModeWait(senderUuid, sendMessage);
            }
            return Result.CANCELLED;
        }

        CachedProfile senderProfile = cache.getPlayerProfile(senderUuid);
        SimplePunishment mute = senderProfile != null ? senderProfile.mutes().chat() : null;
        if (mute != null) {
            sendMessage.accept(punishmentMessageService.getMuteMessage(mute));
            return Result.CANCELLED;
        }

        if (!isStaff && !chatManagementService.recordMessageSent(senderUuid)) {
            sendSlowModeWait(senderUuid, sendMessage);
            return Result.CANCELLED;
        }

        return isStaff ? Result.ALLOWED : checkLiveRules(senderUuid, senderName, message, sendMessage);
    }

    private Result checkLiveRules(UUID senderUuid, String senderName, String message, Consumer<ChatText> sendMessage) {
        LiveChatRules.Outcome outcome = liveRules.evaluate(senderUuid, message);
        if (outcome.blocks()) {
            liveRules.drop(senderUuid);
            chatCommandLogService.addChatMessage(senderUuid.toString(), senderName, message, platform.getPlayerServer(senderUuid),
                    true, outcome.hits());
            sendMessage.accept(localeManager.text("live.blocked"));
            return Result.CANCELLED;
        }
        liveRules.hold(senderUuid, message, outcome.hits());
        if (outcome.warns()) sendMessage.accept(localeManager.text("live.warned"));
        return Result.ALLOWED;
    }

    public void recordChat(ChatSender sender, String message, String serverName, boolean cancelled) {
        UUID senderUuid = sender.getUuid();
        if (cancelled) {
            liveRules.drop(senderUuid);
            return;
        }
        record(senderUuid, sender.getName(), message, serverName, liveRules.takeHeld(senderUuid, message));
    }

    private void record(UUID senderUuid, String senderName, String message, String serverName, List<String> hits) {
        chatMessageCache.addMessage(serverName, senderUuid.toString(), senderName, message);
        chatCommandLogService.addChatMessage(senderUuid.toString(), senderName, message, serverName, false, hits);

        ChatText intercepted = null;
        for (UUID interceptor : networkChatInterceptService.getInterceptors()) {
            if (!receivesInterceptedChat(interceptor, senderUuid, serverName)) continue;
            if (intercepted == null) {
                intercepted = localeManager.text("intercept_chat.format", mapOf("server", serverName, "player", senderName, "message", message));
            }
            platform.sendMessage(interceptor, intercepted);
        }
    }

    private boolean receivesInterceptedChat(UUID interceptor, UUID senderUuid, String serverName) {
        if (interceptor.equals(senderUuid)) return false;
        if (serverName.equals(platform.getPlayerServer(interceptor))) return false;
        return staffActionGate.allows(StaffActors.player(interceptor, platform), StaffRequirements.INTERCEPT_CHAT);
    }

    private void postFromStaffChatMode(UUID senderUuid, String senderName, String message, Consumer<ChatText> sendMessage) {
        try {
            staffActionGate.require(StaffActors.player(senderUuid, platform), StaffRequirements.STAFF);
        } catch (StaffActionDenied denied) {
            staffChatService.setMode(senderUuid, ChatMode.NORMAL);
            sendMessage.accept(localeManager.text("staff_chat.mode_lost"));
            return;
        }
        postToStaffChat(senderUuid, senderName, message);
    }

    private void postWithPrefix(UUID senderUuid, String senderName, String message, Consumer<ChatText> sendMessage) {
        try {
            staffActionGate.require(StaffActors.player(senderUuid, platform), StaffRequirements.STAFF);
        } catch (StaffActionDenied denied) {
            sendMessage.accept(denied.reason());
            return;
        }
        String unprefixed = staffChatConfig.stripPrefix(message).trim();
        if (!unprefixed.isEmpty()) postToStaffChat(senderUuid, senderName, unprefixed);
    }

    private void postToStaffChat(UUID senderUuid, String senderName, String message) {
        String panelName = cache.getStaffDisplayName(senderUuid);
        platform.staffBroadcast(staffChatConfig.formatMessage(ChatText.value(senderName),
                panelName != null ? ChatText.value(panelName) : null, message));
    }

    private void sendSlowModeWait(UUID senderUuid, Consumer<ChatText> sendMessage) {
        int remaining = chatManagementService.getSlowModeRemaining(senderUuid);
        sendMessage.accept(localeManager.text("chat_management.slow_mode_wait",
                mapOf("seconds", String.valueOf(remaining))));
    }
}
