package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.CommandOriginActor;
import gg.modl.minecraft.core.command.ConnectedPlayers;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.text.ChatText;
import net.kyori.adventure.text.ComponentLike;
import revxrsal.commands.Lamp;
import revxrsal.commands.velocity.actor.VelocityCommandActor;

import java.util.UUID;
import java.util.function.Supplier;

class SectionCodeVelocityActor implements VelocityCommandActor, CommandOriginActor, ChatTextActor {
    private final CommandSource source;
    private final CommandOrigin origin;
    private final Lamp<VelocityCommandActor> lamp;

    SectionCodeVelocityActor(CommandSource source, CommandOrigin origin, Lamp<VelocityCommandActor> lamp) {
        this.source = source;
        this.origin = origin;
        this.lamp = lamp;
    }

    static CommandOrigin originOf(CommandSource source, ConnectedPlayers<Player> players, Supplier<ConsoleDispatch> consoleDispatch) {
        if (source instanceof Player player) return players.originOf(player, player.getUniqueId());
        if (source instanceof ConsoleCommandSource) return consoleDispatch.get().origin();
        return CommandOrigin.unrecognized();
    }

    @Override
    public final CommandOrigin origin() {
        return origin;
    }

    @Override
    public final CommandSource source() {
        return source;
    }

    @Override
    public final UUID uniqueId() {
        return origin.actorId();
    }

    @Override
    public final void reply(ComponentLike message) {
        sendRawMessage(message);
    }

    @Override
    public final void error(ComponentLike message) {
        sendRawError(message);
    }

    @Override
    public final void sendRawMessage(String message) {
        sendRawMessage(VelocityChat.component(ChatText.fromLegacy(message)));
    }

    @Override
    public final void reply(ChatText text) {
        sendRawMessage(VelocityChat.component(text));
    }

    @Override
    public final void sendRawError(String message) {
        sendRawMessage(VelocityChat.component(ChatText.error(message)));
    }

    @Override
    public final Lamp<VelocityCommandActor> lamp() {
        return lamp;
    }
}
