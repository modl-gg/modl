package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.fabric.text.Replies;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.Entity;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;

public class FabricCommandActor implements CommandActor {
    private static final String ERROR_COLOR = "&c";

    private final CommandSourceStack source;
    private final Lamp<FabricCommandActor> lamp;

    FabricCommandActor(CommandSourceStack source, Lamp<FabricCommandActor> lamp) {
        this.source = source;
        this.lamp = lamp;
    }

    public final CommandSourceStack source() {
        return source;
    }

    public final boolean isServerConsole() {
        return CommandOrigins.isServerConsole(source);
    }

    @Override
    public final String name() {
        return source.getTextName();
    }

    @Override
    public final UUID uniqueId() {
        Entity entity = source.getEntity();
        return entity != null ? entity.getUUID() : CommandUtil.CONSOLE_UUID;
    }

    @Override
    public final void sendRawMessage(String message) {
        Replies.send(source, message);
    }

    @Override
    public final void sendRawError(String message) {
        Replies.send(source, ERROR_COLOR + message);
    }

    @Override
    public final Lamp<FabricCommandActor> lamp() {
        return lamp;
    }
}
