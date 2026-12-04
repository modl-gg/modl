package gg.modl.backend.update.guard;

import gg.modl.backend.infrastructure.startup.StartRefusedException;

public class UpgradeRefusedException extends StartRefusedException {
    public UpgradeRefusedException(String message) {
        super(message);
    }

    public UpgradeRefusedException(String message, Throwable cause) {
        super(message, cause);
    }
}
