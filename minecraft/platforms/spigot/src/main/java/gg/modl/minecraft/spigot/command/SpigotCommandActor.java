package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.CommandOriginActor;
import gg.modl.minecraft.spigot.SpigotChat;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.ComponentLike;
import org.bukkit.command.CommandSender;
import revxrsal.commands.Lamp;
import revxrsal.commands.bukkit.actor.ActorFactory;
import revxrsal.commands.bukkit.actor.BukkitCommandActor;

import java.util.Optional;
import java.util.UUID;

public final class SpigotCommandActor implements BukkitCommandActor, CommandOriginActor {
    private static final String ERROR_COLOR = "&c";

    private final CommandSender sender;
    private final CommandOrigin origin;
    private final Lamp<BukkitCommandActor> lamp;

    SpigotCommandActor(CommandSender sender, CommandOrigin origin, Lamp<BukkitCommandActor> lamp) {
        this.sender = sender;
        this.origin = origin;
        this.lamp = lamp;
    }

    @Override
    public CommandOrigin origin() {
        return origin;
    }

    @Override
    public CommandSender sender() {
        return sender;
    }

    @Override
    public UUID uniqueId() {
        return origin.actorId();
    }

    @Override
    public void sendRawMessage(String message) {
        SpigotChat.send(sender, message);
    }

    @Override
    public void sendRawError(String message) {
        SpigotChat.send(sender, ERROR_COLOR + message);
    }

    @Override
    public void reply(ComponentLike message) {
        audience().ifPresent(audience -> audience.sendMessage(message));
    }

    @Override
    public Optional<Audience> audience() {
        return sender instanceof Audience ? Optional.of((Audience) sender) : Optional.empty();
    }

    @Override
    public Lamp<BukkitCommandActor> lamp() {
        return lamp;
    }

    public static final class Factory implements ActorFactory<BukkitCommandActor> {
        private final SpigotCommandOrigins origins;

        public Factory(SpigotCommandOrigins origins) {
            this.origins = origins;
        }

        @Override
        public BukkitCommandActor create(CommandSender sender, Lamp<BukkitCommandActor> lamp) {
            return new SpigotCommandActor(sender, origins.of(sender), lamp);
        }
    }
}
