package gg.modl.minecraft.api.http.response;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.List;

@Value
public class LoginCheckResponse {
    ActivePunishments activePunishments;
    List<SyncResponse.PendingStatWipe> pendingStatWipes;
    @Nullable Long firstSeenAt;

    public LoginCheckResponse(ActivePunishments activePunishments, List<SyncResponse.PendingStatWipe> pendingStatWipes,
                              @Nullable Long firstSeenAt) {
        this.activePunishments = activePunishments;
        this.pendingStatWipes = pendingStatWipes;
        this.firstSeenAt = firstSeenAt;
    }

    public LoginCheckResponse(ActivePunishments activePunishments, List<SyncResponse.PendingStatWipe> pendingStatWipes) {
        this(activePunishments, pendingStatWipes, null);
    }
}
