package gg.modl.backend.punishment.type;

public record PunishmentDefaultSettings(boolean silent) {
    public static final PunishmentDefaultSettings ANNOUNCED = new PunishmentDefaultSettings(false);
}
