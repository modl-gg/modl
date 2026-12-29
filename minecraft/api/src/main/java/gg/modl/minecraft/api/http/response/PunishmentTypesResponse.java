package gg.modl.minecraft.api.http.response;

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
        private final @Nullable Boolean voiceToggleDefault;
        private final boolean silentToggleDefault;

        public boolean issuesWithoutSeverity() {
            return Boolean.TRUE.equals(singleSeverityPunishment)
                    || Boolean.TRUE.equals(permanentUntilSkinChange)
                    || Boolean.TRUE.equals(permanentUntilUsernameChange);
        }
    }
}
