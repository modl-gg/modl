package gg.modl.update;

public enum TransactionKind {
    JAR,
    EMBEDDED,
    MANUAL,
    OTHER;

    public boolean supervised() {
        return this == JAR || this == EMBEDDED;
    }
}
