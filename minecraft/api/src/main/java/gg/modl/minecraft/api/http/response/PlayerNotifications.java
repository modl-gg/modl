package gg.modl.minecraft.api.http.response;

import lombok.Value;

import java.util.Collections;
import java.util.List;

@Value
public class PlayerNotifications {
    List<SyncResponse.PlayerNotification> notifications;
    int unreadable;

    public static PlayerNotifications none() {
        return new PlayerNotifications(Collections.<SyncResponse.PlayerNotification>emptyList(), 0);
    }
}
