package gg.modl.backend.punishment.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record PunishmentView(
    String id,
    String issuerName,
    @Nullable Instant issued,
    @Nullable Instant started,
    int typeOrdinal,
    String type,
    List<PunishmentModificationView> modifications,
    List<PunishmentNoteView> notes,
    List<PunishmentEvidenceView> evidence,
    List<String> attachedTicketIds,
    @JsonIgnore Map<String, Object> data,
    @Nullable String playerUuid,
    @Nullable String playerName,
    @JsonIgnore PunishmentStanding standing,
    @JsonIgnore AutomatedReview automatedReview
) {
    @JsonProperty("data")
    public Map<String, Object> releasedData() {
        return standing.releasedDataOver(data);
    }

    public PunishmentView withPlayer(@Nullable String playerUuid, @Nullable String playerName) {
        return new PunishmentView(id, issuerName, issued, started, typeOrdinal, type,
            modifications, notes, evidence, attachedTicketIds, data, playerUuid, playerName, standing, automatedReview);
    }

    public PunishmentView withEvidence(List<PunishmentEvidenceView> evidence) {
        return new PunishmentView(id, issuerName, issued, started, typeOrdinal, type,
            modifications, notes, evidence, attachedTicketIds, data, playerUuid, playerName, standing, automatedReview);
    }
}
