package gg.modl.minecraft.api.http.request;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

@Value
public class PunishmentCreateRequest {
    String targetUuid, issuerName;
    ActionIssuer issuer;
    @Nullable String reason;
    @Nullable String severity, status;
    int typeOrdinal;
    @Nullable Long duration;
    Map<String, Object> data;
    List<String> notes, attachedTicketIds;
}
