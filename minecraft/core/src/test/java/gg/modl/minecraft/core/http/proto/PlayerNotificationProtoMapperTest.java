package gg.modl.minecraft.core.http.proto;

import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.support.TestNotifications;
import gg.modl.proto.fixtures.NoticeFields;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNotificationProtoMapperTest {
    @Test
    void thePluginKnowsExactlyTheNotificationTypesTheBackendSends() {
        List<String> names = Arrays.stream(PlayerNotificationType.values()).map(Enum::name).collect(Collectors.toList());

        assertEquals(Arrays.asList("NOTICE", "PLAYER_WARNING", "MORE_WARNINGS", "TICKET_REPLY", "TICKET_CLOSED"), names);
    }

    @Test
    void aWarningIsReadFromTheFieldsTheBackendSends() {
        SyncResponse.PlayerNotification notification = map("PLAYER_WARNING", fixtureFields("PLAYER_WARNING"));

        assertNotNull(notification.getWarning());
        assertEquals(sample("issuer"), notification.getWarning().getIssuer());
        assertEquals(sample("reason"), notification.getWarning().getReason());
    }

    @Test
    void theCountOfWarningsNotShownIsReadFromTheFieldTheBackendSends() {
        Map<String, Object> data = new HashMap<>();
        NoticeFields.playerNotification("MORE_WARNINGS").forEach(field -> data.put(field, 3));

        assertEquals(3, map("MORE_WARNINGS", data).getMoreWarnings());
        assertNull(map("MORE_WARNINGS", null).getMoreWarnings());
    }

    @Test
    void ticketNotificationsAreReadFromTheFieldsTheBackendSends() {
        for (String type : Arrays.asList("TICKET_REPLY", "TICKET_CLOSED")) {
            SyncResponse.PlayerNotification notification = map(type, fixtureFields(type));

            assertNotNull(notification.getTicket(), type);
            assertEquals(sample("ticketId"), notification.getTicket().getTicketId(), type);
            assertEquals(sample("ticketUrl"), notification.getTicket().getTicketUrl(), type);
        }
        assertEquals(sample("replyAuthor"),
                map("TICKET_REPLY", fixtureFields("TICKET_REPLY")).getTicket().getReplyAuthor());
        assertNull(map("TICKET_CLOSED", fixtureFields("TICKET_CLOSED")).getTicket().getReplyAuthor());
    }

    @Test
    void theFixtureDescribesEveryNotificationTypeWithFields() {
        assertEquals(Arrays.asList("PLAYER_WARNING", "MORE_WARNINGS", "TICKET_REPLY", "TICKET_CLOSED"),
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
    void aBlankReplyAuthorIsNoAuthor() {
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "T1");
        data.put("replyAuthor", " ");

        SyncResponse.PlayerNotification reply = map("TICKET_REPLY", data);

        assertNotNull(reply.getTicket());
        assertNull(reply.getTicket().getReplyAuthor());
    }

    @Test
    void aJoinCarriesItsNotificationsSessionAndFirstVisit() {
        gg.modl.proto.modl.v1.PlayerJoinResponse proto = gg.modl.proto.modl.v1.PlayerJoinResponse.newBuilder()
            .addPlayerNotifications(SyncPlayerNotification.newBuilder()
                .setId("n-1").setMessage("Staff replied").setType("TICKET_REPLY").setTimestamp(10L)
                .setTargetPlayerUuid("11111111-2222-3333-4444-555555555555"))
            .setSessionStartedAt(5L)
            .setFirstSeenAt(3L)
            .build();

        PlayerJoinResponse response = PlayerProtoMapper.toPlayerJoinResponse(proto);

        assertEquals(Long.valueOf(5L), response.getSessionStartedAt());
        assertEquals(Long.valueOf(3L), response.getFirstSeenAt());
        assertEquals(1, response.getPendingNotifications().size());
        SyncResponse.PlayerNotification notification = response.getPendingNotifications().get(0);
        assertEquals("n-1", notification.getId());
        assertEquals("Staff replied", notification.getMessage());
        assertEquals(PlayerNotificationType.TICKET_REPLY, notification.getType());
        assertEquals(Long.valueOf(10L), notification.getTimestamp());
        assertEquals("11111111-2222-3333-4444-555555555555", notification.getTargetPlayerUuid());
        assertNull(notification.getTicket());
    }

    @Test
    void aRefusedJoinHasNoSessionAndNoFirstVisit() {
        PlayerJoinResponse response = PlayerProtoMapper.toPlayerJoinResponse(
            gg.modl.proto.modl.v1.PlayerJoinResponse.getDefaultInstance());

        assertTrue(response.isRefused());
        assertNull(response.getFirstSeenAt());
        assertTrue(response.getPendingNotifications().isEmpty());
    }

    private static SyncResponse.PlayerNotification map(String type, Map<String, Object> data) {
        return TestNotifications.player("n1", "message", type, "uuid", data);
    }
}
