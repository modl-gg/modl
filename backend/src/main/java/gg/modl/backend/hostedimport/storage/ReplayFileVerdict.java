package gg.modl.backend.hostedimport.storage;

public sealed interface ReplayFileVerdict {
    record Kept(int formatVersion) implements ReplayFileVerdict {
    }

    record Refused(boolean fileRemoved) implements ReplayFileVerdict {
    }

    record Missing() implements ReplayFileVerdict {
    }
}
