package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.repository.PlayerNotification;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PlayerNotificationLinksTest {
    private static final String PATH = "/ticket/A-1?key=abc";

    @Test
    void theTicketLinkFollowsThePanelUrlWhenItIsDelivered() {
        InstanceContext context = mock(InstanceContext.class);
        Server instance = TestServers.server("Server", "owner@example.com");
        when(context.instance()).thenReturn(instance);
        PlayerNotificationLinks links = new PlayerNotificationLinks(
            new PublicUrls(new InstanceProperties(null, null, null, null, null, null), context, 8080));
        Map<String, Object> stored = Map.of("id", "n-1", "data", Map.of("ticketId", "A-1", PlayerNotificationLinks.TICKET_PATH, PATH));

        instance.setPublicUrl("https://old.example.com");
        PlayerNotificationView before = links.forDelivery(stored);
        instance.setPublicUrl("https://new.example.com");
        PlayerNotificationView after = links.forDelivery(stored);

        assertThat(before.data()).isEqualTo(Map.of("ticketId", "A-1", "ticketUrl", "https://old.example.com" + PATH));
        assertThat(after.data()).isEqualTo(Map.of("ticketId", "A-1", "ticketUrl", "https://new.example.com" + PATH));
        assertThat(after.id()).isEqualTo("n-1");
        assertThat(stored.get("data")).isEqualTo(Map.of("ticketId", "A-1", PlayerNotificationLinks.TICKET_PATH, PATH));
    }

    @Test
    void aNotificationWithoutATicketPathIsDeliveredAsStored() {
        PlayerNotificationLinks links = new PlayerNotificationLinks(mock(PublicUrls.class));
        Map<String, Object> legacy = Map.of("id", "n-1", "data", Map.of("ticketId", "A-1", "ticketUrl", "https://old.example.com/ticket/A-1"));

        assertThat(links.forDelivery(legacy).data()).isEqualTo(legacy.get("data"));
    }

    @Test
    void theStoredNotificationIsTargetedAtItsPlayerUnderItsStoredId() {
        PlayerNotificationLinks links = new PlayerNotificationLinks(mock(PublicUrls.class));
        PlayerNotification stored = new PlayerNotification("row-1",
            Map.of("id", "payload-1", "type", "ticket_reply", "message", "Reply", "timestamp", 5L), Instant.EPOCH);

        assertThat(links.forDelivery(stored, "player-uuid"))
            .isEqualTo(new PlayerNotificationView("row-1", "ticket_reply", "Reply", 5L, "player-uuid", null));
    }
}
