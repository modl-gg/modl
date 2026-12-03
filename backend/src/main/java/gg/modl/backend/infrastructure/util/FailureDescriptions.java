package gg.modl.backend.infrastructure.util;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

public final class FailureDescriptions {
    private static final String MODL_PACKAGE = "gg.modl.";

    private FailureDescriptions() {
    }

    public static String describe(Throwable failure) {
        Throwable described = failure;
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = failure;
        while (current != null && visited.add(current)) {
            if (current.getMessage() != null && !current.getMessage().isBlank()) {
                described = current;
            }
            if (current.getClass().getName().startsWith(MODL_PACKAGE) && current.getMessage() != null) {
                return current.getMessage();
            }
            current = current.getCause();
        }
        return described.getMessage() != null ? described.getMessage() : described.getClass().getSimpleName();
    }
}
