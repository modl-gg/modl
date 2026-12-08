package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.Throwables;

import java.io.InterruptedIOException;
import java.util.concurrent.TimeoutException;

public final class LoginMessages {
    private static final String BAN_CHECK_FAILED_KEY = "api_errors.ban_check_failed",
            CONNECTION_FAILED_KEY = "api_errors.connection_failed", INVALID_NAME_KEY = "api_errors.invalid_name",
            NOT_CHECKED_KEY = "api_errors.login_check_skipped", STAT_WIPE_KEY = "stat_wipe.kick_message";

    private final LocaleManager localeManager;

    public LoginMessages(LocaleManager localeManager) {
        this.localeManager = localeManager;
    }

    public String failure(Throwable error) {
        Throwable cause = Throwables.rootCause(error);
        if (ApiFailures.isDatabaseMoving(cause)) return localeManager.getMessage(ApiFailures.DATABASE_MOVING_KEY);
        if (cause instanceof TimeoutException || cause instanceof InterruptedIOException
                || cause instanceof PanelUnavailableException) {
            return localeManager.getMessage(CONNECTION_FAILED_KEY);
        }
        if (ApiFailures.isVersionRefusal(cause)) {
            return localeManager.getMessage(CoreState.INCOMPATIBLE.refusalMessageKey());
        }
        return unverifiable();
    }

    public String unverifiable() {
        return localeManager.getMessage(BAN_CHECK_FAILED_KEY);
    }

    public String invalidName() {
        return localeManager.getMessage(INVALID_NAME_KEY);
    }

    public String notChecked() {
        return localeManager.getMessage(NOT_CHECKED_KEY);
    }

    public String statWipe() {
        return localeManager.getMessage(STAT_WIPE_KEY);
    }
}
