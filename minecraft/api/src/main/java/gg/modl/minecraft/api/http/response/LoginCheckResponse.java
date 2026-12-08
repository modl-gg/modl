package gg.modl.minecraft.api.http.response;

import lombok.Value;

import java.util.List;

@Value
public class LoginCheckResponse {
    ActivePunishments activePunishments;
    List<SyncResponse.PendingStatWipe> pendingStatWipes;
}
