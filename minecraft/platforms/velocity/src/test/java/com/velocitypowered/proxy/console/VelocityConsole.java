package com.velocitypowered.proxy.console;

public final class VelocityConsole {
    private boolean ran;

    public void processInput(String command) {
        runCommand(command);
    }

    private void runCommand(String command) {
        ran = !command.isEmpty();
    }

    public boolean ran() {
        return ran;
    }
}
