package gg.modl.backend.punishment.service;

enum ParentEnding {
    PARDONED("Auto-pardoned: parent ban was pardoned"),
    ROLLED_BACK("Auto-pardoned: parent ban was rolled back"),
    LIFTED("Auto-pardoned: parent ban was lifted");

    private final String reason;

    ParentEnding(String reason) {
        this.reason = reason;
    }

    String reason() {
        return reason;
    }
}
