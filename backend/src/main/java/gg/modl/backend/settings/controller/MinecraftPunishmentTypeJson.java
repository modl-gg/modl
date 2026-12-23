package gg.modl.backend.settings.controller;

import gg.modl.backend.settings.data.AppealForm;
import gg.modl.backend.settings.data.OffenseLevelDurations;
import gg.modl.backend.settings.data.PunishmentDurations;
import gg.modl.backend.settings.data.PunishmentPoints;
import gg.modl.backend.settings.data.PunishmentType;
import org.jspecify.annotations.Nullable;

record MinecraftPunishmentTypeJson(
    @Nullable Integer id,
    @Nullable String name,
    @Nullable String category,
    @Nullable Boolean customizable,
    @Nullable Integer ordinal,
    @Nullable PunishmentDurations durations,
    @Nullable Boolean singleSeverityPunishment,
    @Nullable OffenseLevelDurations singleSeverityDurations,
    @Nullable Integer singleSeverityPoints,
    @Nullable PunishmentPoints points,
    @Nullable Integer customPoints,
    @Nullable String staffDescription,
    @Nullable String playerDescription,
    @Nullable Boolean canBeAltBlocking,
    @Nullable Boolean canBeStatWiping,
    @Nullable Boolean appealable,
    @Nullable AppealForm appealForm,
    @Nullable Boolean permanentUntilSkinChange,
    @Nullable Boolean permanentUntilUsernameChange,
    boolean administrative,
    boolean ban,
    boolean gameplay,
    boolean kick,
    boolean mute,
    boolean social
) {
    static MinecraftPunishmentTypeJson of(PunishmentType type) {
        return new MinecraftPunishmentTypeJson(
            type.getId(),
            type.getName(),
            type.getCategory(),
            type.getCustomizable(),
            type.getOrdinal(),
            type.getDurations(),
            type.getSingleSeverityPunishment(),
            type.getSingleSeverityDurations(),
            type.getSingleSeverityPoints(),
            type.getPoints(),
            type.getCustomPoints(),
            type.getStaffDescription(),
            type.getPlayerDescription(),
            type.getCanBeAltBlocking(),
            type.getCanBeStatWiping(),
            type.getAppealable(),
            type.getAppealForm(),
            type.getPermanentUntilSkinChange(),
            type.getPermanentUntilUsernameChange(),
            type.isAdministrative(),
            type.isBan(),
            type.isGameplay(),
            type.isKick(),
            type.isMute(),
            type.isSocial()
        );
    }
}
