package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.StaffChatService.ChatMode;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;

@RequiredArgsConstructor @Command("localchat") @PlayerOnly @StaffOnly
public class LocalChatCommand {
    private final Platform platform;
    private final ChatService chatService;
    private final LocaleManager localeManager;
    private final StaffChatService staffChatService;

    @Description("Switch back to normal chat mode or send a local message")
    public void localChat(CommandActor actor, @Optional @ConsumeRemaining @Nullable String message) {
        if (message == null) message = "";
        UUID senderUuid = actor.uniqueId();

        if (!message.isEmpty()) {
            sendLocalMessage(actor, senderUuid, message);
            return;
        }

        if (staffChatService.getMode(senderUuid) == ChatMode.NORMAL) {
            ChatTextActor.reply(actor, localeManager.text("staff_chat.already_normal"));
            return;
        }

        staffChatService.setMode(senderUuid, ChatMode.NORMAL);
        ChatTextActor.reply(actor, localeManager.text("staff_chat.disabled"));
    }

    private void sendLocalMessage(CommandActor actor, UUID senderUuid, String message) {
        AbstractPlayer player = platform.getAbstractPlayer(senderUuid);
        if (player == null) return;
        chatService.sendLocalChat(senderUuid, player.getName(), message, text -> ChatTextActor.reply(actor, text));
    }
}
