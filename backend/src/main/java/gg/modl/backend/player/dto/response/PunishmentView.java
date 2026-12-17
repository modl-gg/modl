package gg.modl.backend.player.dto.response;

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
    @JsonIgnore @Nullable PunishmentStanding standing
) {
    @JsonProperty("data")
    public Map<String, Object> releasedData() {
        return standing == null ? data : standing.releasedDataOver(data);
    }

    public PunishmentView withPlayer(@Nullable String playerUuid, @Nullable String playerName) {
        return new PunishmentView(id, issuerName, issued, started, typeOrdinal, type,
            modifications, notes, evidence, attachedTicketIds, data, playerUuid, playerName, standing);
    }

    public PunishmentView withEvidence(List<PunishmentEvidenceView> evidence) {
        return new PunishmentView(id, issuerName, issued, started, typeOrdinal, type,
            modifications, notes, evidence, attachedTicketIds, data, playerUuid, playerName, standing);
    }

    public PunishmentView withStanding(PunishmentStanding standing) {
        return new PunishmentView(id, issuerName, issued, started, typeOrdinal, type,
            modifications, notes, evidence, attachedTicketIds, data, playerUuid, playerName, standing);
    }
}
