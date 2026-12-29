package gg.modl.update.state;

public enum TransactionKind {
    JAR,
    EMBEDDED,
    MANUAL,
    OTHER;

    public boolean supervised() {
        return this == JAR || this == EMBEDDED;
    }
}
