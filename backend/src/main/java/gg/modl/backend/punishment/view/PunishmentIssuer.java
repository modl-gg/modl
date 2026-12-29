package gg.modl.backend.punishment.view;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import org.jspecify.annotations.Nullable;

public record PunishmentIssuer(String name, @Nullable String id, PunishmentIssuerKind kind) {
    public static PunishmentIssuer staff(String name, @Nullable String id) {
        return new PunishmentIssuer(name, id, PunishmentIssuerKind.STAFF);
    }

    public static PunishmentIssuer automated(String name) {
        return new PunishmentIssuer(name, null, PunishmentIssuerKind.AUTOMATED);
    }
}
