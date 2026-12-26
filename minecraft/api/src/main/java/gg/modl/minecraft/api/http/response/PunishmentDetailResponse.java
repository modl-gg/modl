package gg.modl.minecraft.api.http.response;

import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.Evidence;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.Punishment;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

@Getter @NoArgsConstructor @AllArgsConstructor
public class PunishmentDetailResponse extends StatusResponse {
    private PunishmentDetail punishment;
    private int status;

    @Override
    public boolean isSuccess() {
        return super.isSuccess() && punishment != null;
    }

    @Getter @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PunishmentDetail {
        private String id, playerUuid;
        private @Nullable String playerName;
        private String issuerName, type;
        private @Nullable Instant issued, started, expires;
        private boolean active;
        private Map<String, Object> data;
        private @Nullable List<Modification> modifications;
        private @Nullable List<Note> notes;
        private @Nullable List<Evidence> evidence;
        private @Nullable List<String> attachedTicketIds;
        private int typeOrdinal;
        private @Nullable List<MuteSlot> channels;
        private @Nullable Boolean voiceChoice;
        private @Nullable EnforcementCategory category;

        public List<Modification> getModifications() {
            return modifications != null ? modifications : Collections.emptyList();
        }

        public boolean hasModification(Predicate<Modification.Type> matcher) {
            return Modification.lastOf(getModifications(), matcher) != null;
        }

        public Punishment toPunishment() {
            Map<String, Object> dataMap = data != null ? new LinkedHashMap<>(data) : new LinkedHashMap<>();
            if (type != null && !type.isEmpty()) dataMap.putIfAbsent(Punishment.DATA_KEY_TYPE_NAME, type);
            return Punishment.builder()
                    .id(id)
                    .issuerName(issuerName)
                    .issued(issued)
                    .started(started)
                    .typeOrdinal(typeOrdinal)
                    .modifications(new ArrayList<>(getModifications()))
                    .notes(notes != null ? new ArrayList<>(notes) : new ArrayList<>())
                    .evidence(evidence != null ? new ArrayList<>(evidence) : new ArrayList<>())
                    .attachedTicketIds(attachedTicketIds != null ? new ArrayList<>(attachedTicketIds) : new ArrayList<>())
                    .dataMap(dataMap)
                    .channels(channels)
                    .voiceChoice(voiceChoice)
                    .category(category)
                    .build();
        }

        public @Nullable Long getEffectiveDuration() {
            Object duration = data != null ? data.get("duration") : null;
            return Modification.effectiveDuration(getModifications(),
                    duration instanceof Number ? ((Number) duration).longValue() : null);
        }
    }
}
