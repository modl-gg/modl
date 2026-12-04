package gg.modl.backend.database.sql;

import gg.modl.backend.infrastructure.startup.StartRefusedException;
import org.jspecify.annotations.Nullable;

final class InstanceLockHeldException extends StartRefusedException {
    InstanceLockHeldException(String message) {
        super(message);
    }

    InstanceLockHeldException(String message, @Nullable Throwable cause) {
        super(message, cause);
    }
}
