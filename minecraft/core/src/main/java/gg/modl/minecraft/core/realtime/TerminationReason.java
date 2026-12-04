package gg.modl.minecraft.core.realtime;

public enum TerminationReason {
    CREDENTIALS_REJECTED("the key was rejected"),
    PROTOCOL_UNSUPPORTED("this plugin's realtime protocol is not supported"),
    PROTOCOL_VIOLATION("protocol violation"),
    STOPPED_BY_BACKEND("stop requested"),
    DISABLED_BY_BACKEND("realtime is disabled");

    private final String description;

    TerminationReason(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
