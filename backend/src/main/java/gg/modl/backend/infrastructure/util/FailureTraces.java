package gg.modl.backend.infrastructure.util;

import java.util.function.Function;

public final class FailureTraces {
    private static final int MAX_CAUSES = 8;

    private FailureTraces() {
    }

    public static RuntimeException withoutMessages(Throwable failure) {
        return withoutMessages(failure, named -> named.getClass().getName());
    }

    public static RuntimeException withoutMessages(Throwable failure, Function<Throwable, String> name) {
        StringBuilder names = new StringBuilder(name.apply(failure));
        Throwable cause = failure.getCause();
        for (int depth = 0; cause != null && depth < MAX_CAUSES; depth++) {
            names.append(" caused by ").append(name.apply(cause));
            cause = cause.getCause();
        }
        RuntimeException trace = new RuntimeException(names.toString());
        trace.setStackTrace(failure.getStackTrace());
        return trace;
    }
}
