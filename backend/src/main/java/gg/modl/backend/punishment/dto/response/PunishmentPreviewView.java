package gg.modl.backend.punishment.dto.response;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder
public record PunishmentPreviewView(
    int status,
    boolean success,
    @Nullable String message,
    @Nullable String socialStatus,
    @Nullable String gameplayStatus,
    int socialPoints,
    int gameplayPoints,
    @Nullable String offenderStatus,
    @Nullable Severity lenient,
    @Nullable Severity regular,
    @Nullable Severity aggravated,
    @Nullable Severity singleSeverity,
    boolean singleSeverityPunishment,
    boolean permanentUntilUsernameChange,
    boolean permanentUntilSkinChange,
    boolean canBeAltBlocking,
    boolean canBeStatWiping,
    @Nullable String category
) {
    public static PunishmentPreviewView error(String message) {
        return builder().status(400).message(message).build();
    }

    @Builder
    public record Severity(
        String severity,
        int points,
        long durationMs,
        String durationFormatted,
        String punishmentType,
        boolean permanent,
        String newSocialStatus,
        String newGameplayStatus,
        int newSocialPoints,
        int newGameplayPoints
    ) {
    }
}
