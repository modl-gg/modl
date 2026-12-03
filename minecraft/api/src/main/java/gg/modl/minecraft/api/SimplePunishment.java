package gg.modl.minecraft.api;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.With;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

@Getter @AllArgsConstructor
public class SimplePunishment {
    private static final String CATEGORY_BAN = "BAN", CATEGORY_MUTE = "MUTE";

    private final String type;
    private final @Nullable String category;
    private final @With @Nullable Long expiration;
    private final String description;
    private final String id;
    private final @Nullable String issuerName;
    private final @Nullable Long issuedAt;
    private final @Nullable String playerDescription;
    private final boolean started;
    private final int ordinal;
    private final boolean silent;

    public boolean isBan() {
        if (category != null) return CATEGORY_BAN.equalsIgnoreCase(category);
        return PunishmentTypeClassifiers.active().isBan(ordinal);
    }

    public boolean isMute() {
        if (category != null) return CATEGORY_MUTE.equalsIgnoreCase(category);
        return PunishmentTypeClassifiers.active().isMute(ordinal);
    }

    public boolean isKick() {
        return PunishmentTypeClassifiers.active().isKick(ordinal);
    }

    public @Nullable String getPlayerFacingReason() {
        return PlayerFacingReason.of(ordinal, description, playerDescription);
    }

    public boolean isPermanent() {
        return expiration == null;
    }

    public boolean isExpired() {
        return expiration != null && expiration < System.currentTimeMillis();
    }

    public @Nullable Instant getIssuedInstant() {
        return issuedAt != null ? Instant.ofEpochMilli(issuedAt) : null;
    }
}
