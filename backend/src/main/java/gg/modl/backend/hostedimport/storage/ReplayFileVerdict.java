package gg.modl.backend.hostedimport.storage;

import org.jspecify.annotations.Nullable;

public sealed interface ReplayFileVerdict {
    record Kept(int formatVersion) implements ReplayFileVerdict {
    }

    record Refused(@Nullable String replayKey) implements ReplayFileVerdict {
    }

    record Missing() implements ReplayFileVerdict {
    }
}
