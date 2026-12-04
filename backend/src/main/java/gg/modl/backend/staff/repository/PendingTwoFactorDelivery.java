package gg.modl.backend.staff.repository;

import gg.modl.backend.staff.data.Staff;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record PendingTwoFactorDelivery(String staffId, @Nullable Instant sessionExpiresAt) {
    public static PendingTwoFactorDelivery of(Staff staff) {
        Long expiresAt = staff.getTwoFactorSessionExpiresAt();
        return new PendingTwoFactorDelivery(staff.requireId(), expiresAt == null ? null : Instant.ofEpochMilli(expiresAt));
    }
}
