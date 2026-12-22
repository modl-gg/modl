package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.config.ConfigManager.ChatManagementConfig;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ChatManagementService;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.StaffChatService.ChatMode;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.staff.StaffCommandUtil;
import gg.modl.minecraft.core.staff.StaffCommandUtil.StaffDisplay;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Subcommand;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;
import gg.modl.minecraft.core.util.Permissions;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor @Command("chat") @StaffOnly
public class ChatCommand {
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final StaffChatService staffChatService;
    private final ChatManagementService chatManagementService;
    private final StaffChatConfig staffChatConfig;
    private final ChatManagementConfig chatManagementConfig;

    @Description("Show chat command help")
    public void showHelp(CommandActor actor) {
        ChatTextActor.reply(actor, localeManager.text("chat_management.help.header"));
        ChatTextActor.reply(actor, localeManager.text("chat_management.help.staff"));
        ChatTextActor.reply(actor, localeManager.text("chat_management.help.toggle"));
        ChatTextActor.reply(actor, localeManager.text("chat_management.help.clear"));
        ChatTextActor.reply(actor, localeManager.text("chat_management.help.slow"));
    }

    @Subcommand("staff")
    @Description("Toggle staff chat mode")
    public void staff(CommandActor actor) {
        if (!staffChatConfig.isEnabled()) {
            ChatTextActor.reply(actor, localeManager.text("staff_chat.feature_disabled"));
            return;
        }

        if (CommandUtil.isConsole(actor)) {
            ChatTextActor.reply(actor, localeManager.text("general.players_only"));
            return;
        }

        UUID senderUuid = actor.uniqueId();
        ChatMode newMode = staffChatService.toggleStaffChat(senderUuid);

        if (newMode == ChatMode.STAFF) ChatTextActor.reply(actor, localeManager.text("staff_chat.enabled"));
        else ChatTextActor.reply(actor, localeManager.text("staff_chat.disabled"));
    }

    @Subcommand("toggle")
    @Description("Toggle public chat on or off")
    @RequiresPermission(Permissions.STAFF_CHAT_TOGGLE)
    public void toggle(CommandActor actor) {
        boolean newState = chatManagementService.toggleChat();

        StaffDisplay display = StaffCommandUtil.resolveActorDisplay(actor, platform, cache, localeManager.consoleWord(), localeManager.staffWord(), true);

        String messageKey = newState ? "chat_management.chat_toggled_on" : "chat_management.chat_toggled_off";
        platform.broadcast(localeManager.text(messageKey, mapOf(
                    "staff", display.getPanelName(),
                    "in-game-name", display.getInGameName()
            )));
    }

    @Subcommand("clear")
    @Description("Clear the chat")
    @RequiresPermission(Permissions.STAFF_CHAT_CLEAR)
    public void clear(CommandActor actor, @Optional @Nullable String countArg) {
        platform.clearChat(chatManagementConfig.linesToClear(countArg));

        StaffDisplay display = StaffCommandUtil.resolveActorDisplay(actor, platform, cache, localeManager.consoleWord(), localeManager.staffWord(), true);
        platform.broadcast(localeManager.text("chat_management.chat_cleared", mapOf(
                "staff", display.getPanelName(),
                "in-game-name", display.getInGameName()
        )));
    }

    @Subcommand("slow")
    @Description("Set or disable slow mode")
    @RequiresPermission(Permissions.STAFF_CHAT_SLOW)
    public void slow(CommandActor actor, @Optional @Nullable String secondsArg) {
        if (secondsArg == null) secondsArg = "";
        StaffDisplay display = StaffCommandUtil.resolveActorDisplay(actor, platform, cache, localeManager.consoleWord(), localeManager.staffWord(), true);

        if (secondsArg.isEmpty()) {
            ChatTextActor.reply(actor, localeManager.text("chat_management.usage_slow"));
            return;
        }

        if (secondsArg.equalsIgnoreCase("off") || secondsArg.equals("0")) {
            chatManagementService.disableSlowMode();
            platform.broadcast(localeManager.text("chat_management.slow_mode_disabled", mapOf(
                    "staff", display.getPanelName(),
                    "in-game-name", display.getInGameName()
            )));
            return;
        }

        try {
            int seconds = Integer.parseInt(secondsArg);
            if (seconds < 1) {
                ChatTextActor.reply(actor, localeManager.text("chat_management.invalid_seconds"));
                return;
            }

            chatManagementService.setSlowMode(seconds);
            platform.broadcast(localeManager.text("chat_management.slow_mode_enabled", mapOf(
                    "staff", display.getPanelName(),
                    "in-game-name", display.getInGameName(),
                    "seconds", String.valueOf(seconds)
            )));
        } catch (NumberFormatException e) {
            ChatTextActor.reply(actor, localeManager.text("chat_management.invalid_seconds"));
        }
    }
}
