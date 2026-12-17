package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.PlayerNotification;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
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
        PlayerNotification stored = notification(Map.of("ticketId", "A-1", PlayerNotificationLinks.TICKET_PATH, PATH));

        instance.setPublicUrl("https://old.example.com");
        PlayerNotificationView before = links.forDelivery(stored, "player-uuid");
        instance.setPublicUrl("https://new.example.com");
        PlayerNotificationView after = links.forDelivery(stored, "player-uuid");

        assertThat(before.data()).isEqualTo(Map.of("ticketId", "A-1", "ticketUrl", "https://old.example.com" + PATH));
        assertThat(after.data()).isEqualTo(Map.of("ticketId", "A-1", "ticketUrl", "https://new.example.com" + PATH));
        assertThat(stored.data()).isEqualTo(Map.of("ticketId", "A-1", PlayerNotificationLinks.TICKET_PATH, PATH));
    }

    @Test
    void aNotificationWithoutATicketPathIsDeliveredAsStored() {
        PlayerNotificationLinks links = new PlayerNotificationLinks(mock(PublicUrls.class));
        PlayerNotification stored = notification(Map.of("ticketId", "A-1", "ticketUrl", "https://old.example.com/ticket/A-1"));

        assertThat(links.forDelivery(stored, "player-uuid").data()).isEqualTo(stored.data());
    }

    @Test
    void theStoredNotificationIsTargetedAtItsPlayerAtItsCreationTime() {
        PlayerNotificationLinks links = new PlayerNotificationLinks(mock(PublicUrls.class));

        assertThat(links.forDelivery(notification(Map.of()), "player-uuid"))
            .isEqualTo(new PlayerNotificationView("n-1", "TICKET_REPLY", "Reply", 5L, "player-uuid", Map.of()));
    }

    @Test
    void aNotificationNeedsAnIdATypeAndAMessage() {
        assertThatThrownBy(() -> new PlayerNotification(" ", "TICKET_REPLY", "Reply", Map.of(), Instant.EPOCH))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PlayerNotification("n-1", "", "Reply", Map.of(), Instant.EPOCH))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PlayerNotification("n-1", "TICKET_REPLY", " ", Map.of(), Instant.EPOCH))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static PlayerNotification notification(Map<String, Object> data) {
        return new PlayerNotification("n-1", "TICKET_REPLY", "Reply", data, Instant.ofEpochMilli(5));
    }
}
