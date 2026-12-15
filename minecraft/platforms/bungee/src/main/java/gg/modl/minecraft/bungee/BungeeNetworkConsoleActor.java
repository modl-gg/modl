package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.NetworkConsoleActor;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import net.md_5.bungee.api.CommandSender;
import revxrsal.commands.Lamp;
import revxrsal.commands.bungee.actor.BungeeCommandActor;

import java.util.UUID;

final class BungeeNetworkConsoleActor implements BungeeCommandActor, NetworkConsoleActor {
    private final CommandSender console;
    private final Lamp<BungeeCommandActor> lamp;
    private final NetworkConsoleRun run;

    BungeeNetworkConsoleActor(CommandSender console, Lamp<BungeeCommandActor> lamp, NetworkConsoleRun run) {
        this.console = console;
        this.lamp = lamp;
        this.run = run;
    }

    @Override
    public NetworkConsoleRun run() {
        return run;
    }

    @Override
    public CommandSender sender() {
        return console;
    }

    @Override
    public UUID uniqueId() {
        return CommandOrigin.networkConsole().actorId();
    }

    @Override
    public Lamp<BungeeCommandActor> lamp() {
        return lamp;
    }
}
