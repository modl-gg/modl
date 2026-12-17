package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.CommandOriginActor;
import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import revxrsal.commands.Lamp;
import revxrsal.commands.bungee.actor.ActorFactory;
import revxrsal.commands.bungee.actor.BungeeCommandActor;

import java.util.UUID;

public final class ConsoleAwareBungeeActor implements BungeeCommandActor, CommandOriginActor {
    private final CommandSender sender;
    private final CommandOrigin origin;
    private final Lamp<BungeeCommandActor> lamp;

    private ConsoleAwareBungeeActor(CommandSender sender, CommandOrigin origin, Lamp<BungeeCommandActor> lamp) {
        this.sender = sender;
        this.origin = origin;
        this.lamp = lamp;
    }

    static CommandOrigin originOf(CommandSender sender, CommandSender console, BungeeConsoleInput consoleInput) {
        if (sender instanceof ProxiedPlayer) return CommandOrigin.player(((ProxiedPlayer) sender).getUniqueId());
        if (sender == console) return consoleInput.dispatch().origin();
        return CommandOrigin.unrecognized();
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
        sender.sendMessage(BungeeChat.component(message));
    }

    @Override
    public void sendRawError(String message) {
        sender.sendMessage(BungeeChat.component(ChatText.error(message)));
    }

    @Override
    public Lamp<BungeeCommandActor> lamp() {
        return lamp;
    }

    public static final class Factory implements ActorFactory<BungeeCommandActor> {
        private final BungeeConsoleInput consoleInput = BungeeConsoleInput.currentThread();

        @Override
        public BungeeCommandActor create(CommandSender sender, Lamp<BungeeCommandActor> lamp) {
            return new ConsoleAwareBungeeActor(sender, originOf(sender, ProxyServer.getInstance().getConsole(), consoleInput), lamp);
        }
    }
}
