package gg.modl.minecraft.fabric.text;

import gg.modl.minecraft.fabric.FabricConsoleLogger;
import gg.modl.minecraft.fabric.command.CommandOrigins;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

public final class Replies {
    private Replies() {
    }

    public static void send(CommandSourceStack source, String legacyText) {
        Component message = FabricText.colored(legacyText);
        if (CommandOrigins.isServerConsole(source)) {
            FabricConsoleLogger.CONSOLE.info(message.getString());
            return;
        }
        source.sendSystemMessage(message);
    }
}
