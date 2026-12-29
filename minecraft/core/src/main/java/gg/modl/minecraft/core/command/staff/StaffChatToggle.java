package gg.modl.minecraft.core.command.staff;

import gg.modl.minecraft.core.chat.StaffChatService;
import gg.modl.minecraft.core.chat.StaffChatService.ChatMode;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandUtil;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.command.CommandActor;

@RequiredArgsConstructor
public final class StaffChatToggle {
    static final String FEATURE_DISABLED_KEY = "staff_chat.feature_disabled";

    private final StaffChatService staffChatService;
    private final StaffChatConfig staffChatConfig;
    private final LocaleManager localeManager;

    public void toggle(CommandActor actor) {
        ChatTextActor.reply(actor, localeManager.text(answerKey(actor)));
    }

    private String answerKey(CommandActor actor) {
        if (!staffChatConfig.isEnabled()) return FEATURE_DISABLED_KEY;
        if (CommandUtil.isConsole(actor)) return "general.players_only";
        return staffChatService.toggleStaffChat(actor.uniqueId()) == ChatMode.STAFF
                ? "staff_chat.enabled" : "staff_chat.disabled";
    }
}
