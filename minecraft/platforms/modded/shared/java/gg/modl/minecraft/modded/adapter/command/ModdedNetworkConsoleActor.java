package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.NetworkConsoleActor;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import net.minecraft.commands.CommandSourceStack;
import revxrsal.commands.Lamp;

final class ModdedNetworkConsoleActor extends ModdedCommandActor implements NetworkConsoleActor {
    private final NetworkConsoleRun run;

    ModdedNetworkConsoleActor(CommandSourceStack console, Lamp<ModdedCommandActor> lamp, NetworkConsoleRun run) {
        super(console, CommandOrigin.networkConsole(), lamp);
        this.run = run;
    }

    @Override
    public NetworkConsoleRun run() {
        return run;
    }
}
