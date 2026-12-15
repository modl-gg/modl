package gg.modl.backend.update.deployment;

import gg.modl.backend.infrastructure.startup.StartRefusedException;

public final class LauncherProtocolException extends StartRefusedException {
    public LauncherProtocolException(String reason) {
        super(reason);
    }
}
