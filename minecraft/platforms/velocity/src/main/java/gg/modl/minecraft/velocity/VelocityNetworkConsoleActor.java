package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.NetworkConsoleActor;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import revxrsal.commands.Lamp;
import revxrsal.commands.velocity.actor.VelocityCommandActor;

final class VelocityNetworkConsoleActor extends SectionCodeVelocityActor implements NetworkConsoleActor {
    private final NetworkConsoleRun run;

    VelocityNetworkConsoleActor(CommandSource console, Lamp<VelocityCommandActor> lamp, NetworkConsoleRun run) {
        super(console, CommandOrigin.networkConsole(), lamp);
        this.run = run;
    }

    @Override
    public NetworkConsoleRun run() {
        return run;
    }
}
