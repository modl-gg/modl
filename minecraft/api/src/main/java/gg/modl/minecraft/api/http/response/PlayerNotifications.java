package gg.modl.minecraft.api.http.response;

import lombok.Value;

import java.util.List;

@Value
public class PlayerNotifications {
    List<SyncResponse.PlayerNotification> notifications;
    int unreadable;
}
