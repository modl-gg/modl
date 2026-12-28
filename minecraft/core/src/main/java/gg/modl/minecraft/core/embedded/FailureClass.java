package gg.modl.minecraft.core.embedded;

public enum FailureClass {
    ACQUISITION,
    HOST,
    INTEGRITY,
    START;

    public boolean consumesUpdateAttempt() {
        return this == START;
    }

    public boolean defersUpdate() {
        return this == ACQUISITION;
    }

    public boolean abandonsUpdate() {
        return this == INTEGRITY;
    }
}
