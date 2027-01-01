package gg.modl.backend.serverkey;

import java.util.Arrays;
import java.util.Optional;

public enum ServerKeyScope {
    FULL,
    BEHIND_PROXY;

    public static Optional<ServerKeyScope> named(String name) {
        return Arrays.stream(values()).filter(scope -> scope.name().equals(name)).findFirst();
    }

    public boolean isMemberOnly() {
        return this == BEHIND_PROXY;
    }
}
