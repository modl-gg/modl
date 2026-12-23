package gg.modl.minecraft.core.impl.http.proto;

import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.PlayerNotifications;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PlayerNotificationProtoMapperTest {

    @Test
    @SuppressWarnings("deprecation")
    void aJoinReadsTheTypedNotificationsAndIgnoresTheLegacyCopy() {
        gg.modl.proto.modl.v1.PlayerJoinResponse proto = gg.modl.proto.modl.v1.PlayerJoinResponse.newBuilder()
            .addPlayerNotifications(SyncPlayerNotification.newBuilder()
                .setId("n-1").setMessage("Staff replied").setType("TICKET_REPLY").setTimestamp(10L)
                .setTargetPlayerUuid("11111111-2222-3333-4444-555555555555"))
            .addPendingNotifications(legacy("n-legacy", "Other", "TICKET_REPLY"))
            .setSessionStartedAt(5L)
            .build();

        PlayerJoinResponse response = PlayerProtoMapper.toPlayerJoinResponse(proto);

        PlayerNotifications pending = response.getPendingNotifications();
        assertEquals(0, pending.getUnreadable());
        assertEquals(1, pending.getNotifications().size());
        SyncResponse.PlayerNotification notification = pending.getNotifications().get(0);
        assertEquals("n-1", notification.getId());
        assertEquals("Staff replied", notification.getMessage());
        assertEquals("TICKET_REPLY", notification.getType());
        assertEquals(Long.valueOf(10L), notification.getTimestamp());
        assertEquals("11111111-2222-3333-4444-555555555555", notification.getTargetPlayerUuid());
        assertNull(notification.getData());
    }

    @Test
    void anOlderBackendThatSendsOnlyTheLegacyStructIsStillRead() {
        PlayerNotifications pending = PlayerNotificationProtoMapper.read(
            Collections.<SyncPlayerNotification>emptyList(),
            Arrays.asList(legacy("n-1", "Staff replied", "TICKET_REPLY"),
                Struct.newBuilder().putFields("id", text("n-2")).build()));

        assertEquals(1, pending.getUnreadable());
        assertEquals(1, pending.getNotifications().size());
        SyncResponse.PlayerNotification notification = pending.getNotifications().get(0);
        assertEquals("n-1", notification.getId());
        assertEquals(Long.valueOf(42L), notification.getTimestamp());
        assertEquals("T-1", notification.getData().get("ticketId"));
    }

    @Test
    void noNotificationsAtAllReadAsNone() {
        PlayerNotifications pending = PlayerNotificationProtoMapper.read(
            Collections.<SyncPlayerNotification>emptyList(), Collections.<Struct>emptyList());

        assertEquals(PlayerNotifications.none(), pending);
    }

    private static Struct legacy(String id, String message, String type) {
        return Struct.newBuilder()
            .putFields("id", text(id))
            .putFields("message", text(message))
            .putFields("type", text(type))
            .putFields("timestamp", Value.newBuilder().setNumberValue(42).build())
            .putFields("data", Value.newBuilder().setStructValue(Struct.newBuilder().putFields("ticketId", text("T-1"))).build())
            .build();
    }

    private static Value text(String value) {
        return Value.newBuilder().setStringValue(value).build();
    }
}
