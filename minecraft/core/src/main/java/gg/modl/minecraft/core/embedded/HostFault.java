package gg.modl.minecraft.core.embedded;

import org.jspecify.annotations.Nullable;

import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class HostFault {
    private static final int LONGEST_CAUSE_CHAIN = 50;
    private static final List<String> HOST_STATES = Collections.unmodifiableList(Arrays.asList("08", "28", "53", "57P"));

    private HostFault() {
    }

    static boolean isBehind(@Nullable Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < LONGEST_CAUSE_CHAIN; depth++) {
            if (isHostFault(cause)) return true;
            cause = cause.getCause();
        }
        return false;
    }

    private static boolean isHostFault(Throwable cause) {
        if (cause instanceof SQLException) {
            String state = ((SQLException) cause).getSQLState();
            return state != null && HOST_STATES.stream().anyMatch(state::startsWith);
        }
        return cause instanceof SocketException || cause instanceof SocketTimeoutException || cause instanceof UnknownHostException;
    }
}
