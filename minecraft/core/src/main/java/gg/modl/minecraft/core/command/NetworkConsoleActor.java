package gg.modl.minecraft.core.command;

public interface NetworkConsoleActor extends CommandOriginActor {
    NetworkConsoleRun run();

    @Override
    default CommandOrigin origin() {
        return CommandOrigin.networkConsole();
    }
}
