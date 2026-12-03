package gg.modl.backend.instance.setup;

import org.jspecify.annotations.Nullable;

public record SetupClient(@Nullable String key) {
    public static SetupClient identifiedBy(String networkKey) {
        return new SetupClient(networkKey);
    }

    public static SetupClient unidentified() {
        return new SetupClient(null);
    }
}
