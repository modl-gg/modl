package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.text.ChatText;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;

public interface StaffActor {
    CommandOrigin origin();

    UUID uuid();

    default boolean isConsole() {
        return origin().actsAsConsole();
    }

    void reply(String message);

    void reply(ChatText text);

    CommandActor commandActor();
}
