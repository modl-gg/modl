package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.NetworkConsoleActor;
import gg.modl.minecraft.core.command.NetworkConsoleRun;

public final class FakeNetworkConsole extends FakeCommandActor implements NetworkConsoleActor {
    private volatile NetworkConsoleRun run = new NetworkConsoleRun();

    public FakeNetworkConsole() {
        super(CommandOrigin.networkConsole(), "CONSOLE");
    }

    public FakeNetworkConsole forRun(NetworkConsoleRun run) {
        this.run = run;
        return this;
    }

    @Override
    public NetworkConsoleRun run() {
        return run;
    }
}
