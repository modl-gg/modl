package gg.modl.backend.update.launcher;

import gg.modl.backend.update.deployment.LauncherProtocol;

record ChildExit(int code, boolean timedOut) {
    static final int OUT_OF_MEMORY = 3;

    boolean outOfMemory() {
        return code == OUT_OF_MEMORY;
    }

    boolean restartForUpdate() {
        return code == LauncherProtocol.RESTART_FOR_UPDATE_EXIT_CODE;
    }

    boolean restartRequested() {
        return code == LauncherProtocol.RESTART_EXIT_CODE;
    }
}
