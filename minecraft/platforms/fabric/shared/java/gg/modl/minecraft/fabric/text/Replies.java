package gg.modl.minecraft.fabric.text;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.fabric.FabricConsole;
import gg.modl.minecraft.fabric.mixin.CommandSourceStackAccess;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

public final class Replies {
    private Replies() {
    }

    public static void send(CommandSourceStack source, String legacyText) {
        send(source, ChatText.fromLegacy(legacyText));
    }

    public static void send(CommandSourceStack source, ChatText text) {
        Component message = FabricText.colored(text);
        CommandSourceStackAccess stack = (CommandSourceStackAccess) source;
        CommandSource issuer = stack.modl$source();
        if (issuer instanceof MinecraftServer) {
            FabricConsole.LOGGER.info(message.getString());
            return;
        }
        if (!stack.modl$silent()) issuer.sendSystemMessage(message);
    }
}
