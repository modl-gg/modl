package gg.modl.backend.appeal.data;

import java.time.Instant;

public record AppealCode(String punishmentId, String playerUuid, String code, Instant expiresAt) {
    @Override
    public String toString() {
        return "AppealCode[punishmentId=" + punishmentId + "]";
    }
}
