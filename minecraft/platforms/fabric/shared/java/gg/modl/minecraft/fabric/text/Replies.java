package gg.modl.minecraft.fabric.text;

import gg.modl.minecraft.fabric.FabricConsoleLogger;
import gg.modl.minecraft.fabric.mixin.CommandSourceStackAccess;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

public final class Replies {
    private Replies() {
    }

    public static void send(CommandSourceStack source, String legacyText) {
        Component message = FabricText.colored(legacyText);
        CommandSourceStackAccess stack = (CommandSourceStackAccess) source;
        CommandSource issuer = stack.modl$source();
        if (issuer instanceof MinecraftServer) {
            FabricConsoleLogger.CONSOLE.info(message.getString());
            return;
        }
        if (!stack.modl$silent()) issuer.sendSystemMessage(message);
    }
}
