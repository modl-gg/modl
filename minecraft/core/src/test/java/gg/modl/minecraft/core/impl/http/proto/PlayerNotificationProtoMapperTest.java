package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.SyncResponse;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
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

    private static SyncResponse.PlayerNotification map(String type, Map<String, Object> data) {
        return PlayerNotificationProtoMapper.toPlayerNotification("n1", "message", type, "uuid", data, 1L);
    }
}
