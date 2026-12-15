package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.fabric.text.Replies;
import gg.modl.minecraft.fabric.compat.Profiles;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class FabricCommandActor implements CommandActor {
    private static final String ERROR_COLOR = "&c";
    private static final UUID UNRECOGNIZED_ORIGIN = UUID.nameUUIDFromBytes("modl:unrecognized-command-origin".getBytes(StandardCharsets.UTF_8));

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
        @Nullable ServerPlayer player = CommandOrigins.playerOf(source);
        return player != null ? Profiles.name(player.getGameProfile()) : source.getTextName();
    }

    @Override
    public final UUID uniqueId() {
        @Nullable ServerPlayer player = CommandOrigins.playerOf(source);
        if (player != null) return player.getUUID();
        return CommandOrigins.isAnyConsole(source) ? CommandUtil.CONSOLE_UUID : UNRECOGNIZED_ORIGIN;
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
