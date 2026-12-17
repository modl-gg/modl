package gg.modl.minecraft.core.command;

public enum ConsoleDispatch {
    CONSOLE_INPUT,
    FUNCTION,
    OTHER;

    public CommandOrigin origin() {
        switch (this) {
            case CONSOLE_INPUT:
                return CommandOrigin.serverConsole();
            case FUNCTION:
                return CommandOrigin.function();
            case OTHER:
                return CommandOrigin.indirectConsole();
        }
        throw new IllegalStateException("Unknown console dispatch " + this);
    }
}
