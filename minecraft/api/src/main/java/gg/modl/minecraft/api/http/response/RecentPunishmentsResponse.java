package gg.modl.minecraft.api.http.response;

import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.Evidence;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Note;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Getter @NoArgsConstructor @AllArgsConstructor
public class RecentPunishmentsResponse extends StatusResponse {
    private List<RecentPunishment> punishments;
    private int status;

    @Getter @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RecentPunishment {
        private @Nullable String playerName;
        private String playerUuid, id, issuerName;
        private @Nullable Instant issued, started;
        private String type;
        private @Nullable Integer typeOrdinal;
        private List<Modification> modifications;
        private List<Note> notes;
        private List<Evidence> evidence;
        private List<String> attachedTicketIds;
        private @Nullable Map<String, Object> data;
        private @Nullable List<MuteSlot> channels;
        private @Nullable Boolean voiceChoice;
        private @Nullable EnforcementCategory category;

        public List<Modification> getModifications() {
            return modifications != null ? modifications : Collections.emptyList();
        }

        public List<Note> getNotes() {
            return notes != null ? notes : Collections.emptyList();
        }

        public List<Evidence> getEvidence() {
            return evidence != null ? evidence : Collections.emptyList();
        }

        public Map<String, Object> getData() {
            return data != null ? data : Collections.emptyMap();
        }

        public int getTypeOrdinal() {
            return typeOrdinal != null ? typeOrdinal : 0;
        }
    }
}
