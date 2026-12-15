package gg.modl.backend.update.install;

import gg.modl.backend.update.UpdateErrors;
import org.jspecify.annotations.Nullable;

public final class UnfinishedUpdateException extends Exception {
    private static final long serialVersionUID = 1L;

    private final String reason;
    private final String code;

    private UnfinishedUpdateException(String reason, String code, @Nullable Throwable cause) {
        super(reason, cause);
        this.reason = reason;
        this.code = code;
    }

    static UnfinishedUpdateException pending(String version, String pendingFile) {
        return new UnfinishedUpdateException("The update to modl " + version + " is not finished yet (" + pendingFile
            + "). Start modl to finish it.", UpdateErrors.IN_PROGRESS, null);
    }

    static UnfinishedUpdateException damaged(String pendingFile, Exception cause) {
        return new UnfinishedUpdateException(pendingFile + " cannot be read, so no update can be installed until it is moved away"
            + " or restored", UpdateErrors.STATE_DAMAGED, cause);
    }

    public String reason() {
        return reason;
    }

    public String code() {
        return code;
    }
}
