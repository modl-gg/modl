package gg.modl.backend.infrastructure.startup;

import org.jspecify.annotations.Nullable;

public class StartRefusedException extends IllegalStateException {
    public StartRefusedException(String reason) {
        super(reason);
    }

    public StartRefusedException(String reason, @Nullable Throwable cause) {
        super(reason, cause);
    }
}
