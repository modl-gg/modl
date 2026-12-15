package gg.modl.backend.update.launcher;

import gg.modl.backend.update.deployment.LauncherProtocol;

record ChildExit(int code, boolean timedOut) {
    boolean restartForUpdate() {
        return code == LauncherProtocol.RESTART_FOR_UPDATE_EXIT_CODE;
    }

    boolean restartRequested() {
        return code == LauncherProtocol.RESTART_EXIT_CODE;
    }
}
