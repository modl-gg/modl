package gg.modl.minecraft.modded.adapter.text;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.modded.ModdedConsole;
import gg.modl.minecraft.modded.adapter.mixin.CommandSourceStackAccess;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

public final class Replies {
    private Replies() {
    }

    public static void send(CommandSourceStack source, ChatText text) {
        Component message = ModdedText.colored(text);
        CommandSourceStackAccess stack = (CommandSourceStackAccess) source;
        CommandSource issuer = stack.modl$source();
        if (issuer instanceof MinecraftServer) {
            ModdedConsole.LOGGER.info(message.getString());
            return;
        }
        if (!stack.modl$silent()) issuer.sendSystemMessage(message);
    }
}
