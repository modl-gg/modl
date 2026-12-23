package gg.modl.minecraft.api.http.response;

import gg.modl.minecraft.api.VoiceScope;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.List;

@Getter @NoArgsConstructor @AllArgsConstructor
public class PunishmentTypesResponse extends StatusResponse {
    private List<PunishmentTypeData> data;
    private int status;

    @Getter @AllArgsConstructor
    public static class PunishmentTypeData {
        private final String name, category, staffDescription, playerDescription;
        private final Object durations, points;
        private final @Nullable Integer customPoints;
        private final @Nullable Boolean canBeAltBlocking, canBeStatWiping, singleSeverityPunishment,
                permanentUntilSkinChange, permanentUntilUsernameChange;
        private final int id, ordinal;
        private final boolean isCustomizable;
        private final VoiceScope voiceScope;

        public PunishmentTypeData(String name, String category, String staffDescription, String playerDescription,
                                  Object durations, Object points, @Nullable Integer customPoints,
                                  @Nullable Boolean canBeAltBlocking, @Nullable Boolean canBeStatWiping,
                                  @Nullable Boolean singleSeverityPunishment, @Nullable Boolean permanentUntilSkinChange,
                                  @Nullable Boolean permanentUntilUsernameChange, int id, int ordinal,
                                  boolean isCustomizable) {
            this(name, category, staffDescription, playerDescription, durations, points, customPoints, canBeAltBlocking,
                    canBeStatWiping, singleSeverityPunishment, permanentUntilSkinChange, permanentUntilUsernameChange, id,
                    ordinal, isCustomizable, VoiceScope.UNKNOWN);
        }
    }
}
