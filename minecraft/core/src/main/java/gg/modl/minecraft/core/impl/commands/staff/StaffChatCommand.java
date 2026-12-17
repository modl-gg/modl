package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.StaffChatService.ChatMode;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.staff.StaffCommandUtil;
import gg.modl.minecraft.core.staff.StaffCommandUtil.StaffDisplay;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;

@RequiredArgsConstructor @Command("staffchat") @StaffOnly
public class StaffChatCommand {
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final StaffChatService staffChatService;
    private final StaffChatConfig staffChatConfig;

    @Description("Toggle staff chat mode or send a message to staff chat")
    public void staffChat(CommandActor actor, @Optional @ConsumeRemaining @Nullable String message) {
        if (message == null) message = "";

        if (!staffChatConfig.isEnabled()) {
            ChatTextActor.reply(actor, localeManager.text("staff_chat.feature_disabled"));
            return;
        }

        if (!message.isEmpty()) {
            sendStaffChatMessage(actor, message);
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

    private void sendStaffChatMessage(CommandActor actor, String message) {
        if (CommandUtil.isConsole(actor)) {
            String consoleName = localeManager.getMessage("general.console");
            ChatText line = staffChatConfig.formatMessage(consoleName, consoleName, message);
            platform.staffBroadcast(line);
            ChatTextActor.reply(actor, line);
            return;
        }

        UUID senderUuid = actor.uniqueId();
        StaffDisplay display = StaffCommandUtil.resolvePlayerDisplay(senderUuid, platform, cache, localeManager.getStaffWord());

        platform.staffBroadcast(staffChatConfig.formatMessage(display.getInGameName(), display.getPanelName(), message));
    }
}

