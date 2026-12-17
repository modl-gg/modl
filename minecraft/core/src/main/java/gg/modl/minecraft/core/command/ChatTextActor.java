package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.text.ChatText;
import revxrsal.commands.command.CommandActor;

public interface ChatTextActor {
    void reply(ChatText text);

    static void reply(CommandActor actor, ChatText text) {
        if (actor instanceof ChatTextActor) {
            ((ChatTextActor) actor).reply(text);
        } else {
            actor.reply(text.legacyText());
        }
    }
}
