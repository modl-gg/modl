package gg.modl.backend.screening.settings;

public record ScreeningUse(ScreeningConnection connection, boolean local, boolean acknowledged) {
    public boolean allowed() {
        return connection.kind() == ScreeningKind.MODERATION_API || local || acknowledged;
    }
}
