package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.CommandOriginActor;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.spigot.SpigotChat;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.ComponentLike;
import org.bukkit.command.CommandSender;
import revxrsal.commands.Lamp;
import revxrsal.commands.bukkit.actor.ActorFactory;
import revxrsal.commands.bukkit.actor.BukkitCommandActor;

import java.util.Optional;
import java.util.UUID;

public final class SpigotCommandActor implements BukkitCommandActor, CommandOriginActor, ChatTextActor {
    private final CommandSender sender;
    private final CommandOrigin origin;
    private final Lamp<BukkitCommandActor> lamp;
    private final SpigotChat chat;

    SpigotCommandActor(CommandSender sender, CommandOrigin origin, Lamp<BukkitCommandActor> lamp, SpigotChat chat) {
        this.sender = sender;
        this.origin = origin;
        this.lamp = lamp;
        this.chat = chat;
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
        chat.send(sender, ChatText.fromLegacy(message));
    }

    @Override
    public void reply(ChatText text) {
        chat.send(sender, text);
    }

    @Override
    public void sendRawError(String message) {
        chat.send(sender, ChatText.error(message));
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
        private final SpigotChat chat;

        public Factory(SpigotCommandOrigins origins, SpigotChat chat) {
            this.origins = origins;
            this.chat = chat;
        }

        @Override
        public BukkitCommandActor create(CommandSender sender, Lamp<BukkitCommandActor> lamp) {
            return new SpigotCommandActor(sender, origins.of(sender), lamp, chat);
        }
    }
}
