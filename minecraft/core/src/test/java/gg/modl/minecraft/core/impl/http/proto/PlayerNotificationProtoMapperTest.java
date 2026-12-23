package gg.modl.minecraft.core.impl.http.proto;

import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.PlayerNotifications;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.support.TestNotifications;
import gg.modl.proto.fixtures.NoticeFields;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class PlayerNotificationProtoMapperTest {
    @Test
    void thePluginKnowsExactlyTheNotificationTypesTheBackendSends() {
        List<String> names = Arrays.stream(PlayerNotificationType.values()).map(Enum::name).collect(Collectors.toList());

        assertEquals(Arrays.asList("NOTICE", "PLAYER_WARNING", "TICKET_REPLY", "TICKET_CLOSED"), names);
    }

    @Test
    void aWarningIsReadFromTheFieldsTheBackendSends() {
        SyncResponse.PlayerNotification notification = map("PLAYER_WARNING", fixtureFields("PLAYER_WARNING"));

        assertNotNull(notification.getWarning());
        assertEquals(sample("issuer"), notification.getWarning().getIssuer());
        assertEquals(sample("reason"), notification.getWarning().getReason());
    }

    @Test
    void ticketNotificationsAreReadFromTheFieldsTheBackendSends() {
        for (String type : Arrays.asList("TICKET_REPLY", "TICKET_CLOSED")) {
            SyncResponse.PlayerNotification notification = map(type, fixtureFields(type));

            assertNotNull(notification.getTicket(), type);
            assertEquals(sample("ticketId"), notification.getTicket().getTicketId(), type);
            assertEquals(sample("ticketUrl"), notification.getTicket().getTicketUrl(), type);
        }
    }

    @Test
    void theFixtureDescribesEveryNotificationTypeWithFields() {
        assertEquals(Arrays.asList("PLAYER_WARNING", "TICKET_REPLY", "TICKET_CLOSED"),
                new ArrayList<>(NoticeFields.playerNotifications().keySet()));
    }

    private static Map<String, Object> fixtureFields(String type) {
        Map<String, Object> data = new HashMap<>();
        for (String field : NoticeFields.playerNotification(type)) data.put(field, sample(field));
        return data;
    }

    private static String sample(String field) {
        return field + "-value";
    }

    @Test
    void aWarningCarriesItsIssuerAndReason() {
        Map<String, Object> data = new HashMap<>();
        data.put("issuer", "Mod");
        data.put("reason", "spam");

        SyncResponse.PlayerNotification notification = map("PLAYER_WARNING", data);

        assertEquals(PlayerNotificationType.PLAYER_WARNING, notification.getType());
        assertNotNull(notification.getWarning());
        assertEquals("Mod", notification.getWarning().getIssuer());
        assertEquals("spam", notification.getWarning().getReason());
    }

    @Test
    void aWarningWithoutItsFieldsIsShownAsANotice() {
        SyncResponse.PlayerNotification notification = map("PLAYER_WARNING", null);

        assertEquals(PlayerNotificationType.NOTICE, notification.getType());
        assertNull(notification.getWarning());
    }

    @Test
    void aTicketReplyCarriesItsTicketAndUnknownTypesBecomeNotices() {
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "T1");
        data.put("ticketUrl", "https://panel.example.com/ticket/T1");

        SyncResponse.PlayerNotification reply = map("TICKET_CLOSED", data);

        assertEquals(PlayerNotificationType.TICKET_CLOSED, reply.getType());
        assertNotNull(reply.getTicket());
        assertEquals("T1", reply.getTicket().getTicketId());
        assertEquals(PlayerNotificationType.NOTICE, map("ARCHIVED_KIND", data).getType());
        assertNull(map("ARCHIVED_KIND", data).getTicket());
    }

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
        assertEquals(PlayerNotificationType.TICKET_REPLY, notification.getType());
        assertEquals(Long.valueOf(10L), notification.getTimestamp());
        assertEquals("11111111-2222-3333-4444-555555555555", notification.getTargetPlayerUuid());
        assertNull(notification.getTicket());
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
        assertNotNull(notification.getTicket());
        assertEquals("T-1", notification.getTicket().getTicketId());
    }

    @Test
    void noNotificationsAtAllReadAsNone() {
        PlayerNotifications pending = PlayerNotificationProtoMapper.read(
            Collections.<SyncPlayerNotification>emptyList(), Collections.<Struct>emptyList());

        assertEquals(new PlayerNotifications(Collections.<SyncResponse.PlayerNotification>emptyList(), 0), pending);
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

    private static SyncResponse.PlayerNotification map(String type, Map<String, Object> data) {
        return TestNotifications.player("n1", "message", type, "uuid", data);
    }
}
