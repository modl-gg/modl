package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.CommandOriginActor;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.fabric.text.Replies;
import gg.modl.minecraft.fabric.compat.Profiles;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.CommandSourceStack;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;

public class FabricCommandActor implements CommandActor, CommandOriginActor, ChatTextActor {
    private final CommandSourceStack source;
    private final CommandOrigin origin;
    private final Lamp<FabricCommandActor> lamp;

    FabricCommandActor(CommandSourceStack source, CommandOrigin origin, Lamp<FabricCommandActor> lamp) {
        this.source = source;
        this.origin = origin;
        this.lamp = lamp;
    }

    public final CommandSourceStack source() {
        return source;
    }

    @Override
    public final CommandOrigin origin() {
        return origin;
    }

    @Override
    public final String name() {
        @Nullable UUID acting = origin.actingPlayer();
        @Nullable MinecraftServer server = source.getServer();
        @Nullable ServerPlayer player = acting == null || server == null ? null : server.getPlayerList().getPlayer(acting);
        return player != null ? Profiles.name(player.getGameProfile()) : source.getTextName();
    }

    @Override
    public final UUID uniqueId() {
        return origin.actorId();
    }

    @Override
    public final void sendRawMessage(String message) {
        Replies.send(source, ChatText.fromLegacy(message));
    }

    @Override
    public final void reply(ChatText text) {
        Replies.send(source, text);
    }

    @Override
    public final void sendRawError(String message) {
        Replies.send(source, ChatText.error(message));
    }

    @Override
    public final Lamp<FabricCommandActor> lamp() {
        return lamp;
    }
}
