package gg.modl.backend.audit.data;

public enum AuditLevel {
    INFO("info"),
    MODERATION("moderation");

    private final String storedName;

    AuditLevel(String storedName) {
        this.storedName = storedName;
    }

    public String storedName() {
        return storedName;
    }
}
