package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.NetworkConsoleActor;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import net.minecraft.commands.CommandSourceStack;
import revxrsal.commands.Lamp;

final class FabricNetworkConsoleActor extends FabricCommandActor implements NetworkConsoleActor {
    private final NetworkConsoleRun run;

    FabricNetworkConsoleActor(CommandSourceStack console, Lamp<FabricCommandActor> lamp, NetworkConsoleRun run) {
        super(console, CommandOrigin.networkConsole(), lamp);
        this.run = run;
    }

    @Override
    public NetworkConsoleRun run() {
        return run;
    }
}
