package gg.modl.backend.webhook;

public enum WebhookFailureReason {
    REJECTED(false),
    RATE_LIMITED(true),
    DISCORD_ERROR(true),
    UNREACHABLE(true),
    INVALID_URL(false);

    private final boolean temporary;

    WebhookFailureReason(boolean temporary) {
        this.temporary = temporary;
    }

    boolean temporary() {
        return temporary;
    }
}
