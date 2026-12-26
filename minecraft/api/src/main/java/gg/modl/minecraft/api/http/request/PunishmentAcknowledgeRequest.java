package gg.modl.minecraft.api.http.request;

import lombok.Value;

@Value
public class PunishmentAcknowledgeRequest {
    String punishmentId, playerUuid;
    boolean success;
}
