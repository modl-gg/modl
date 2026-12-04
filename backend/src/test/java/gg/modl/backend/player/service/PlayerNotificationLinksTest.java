package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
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
        Map<String, Object> before = links.forDelivery(stored);
        instance.setPublicUrl("https://new.example.com");
        Map<String, Object> after = links.forDelivery(stored);

        assertThat(before.get("data")).isEqualTo(Map.of("ticketId", "A-1", "ticketUrl", "https://old.example.com" + PATH));
        assertThat(after.get("data")).isEqualTo(Map.of("ticketId", "A-1", "ticketUrl", "https://new.example.com" + PATH));
        assertThat(after.get("id")).isEqualTo("n-1");
        assertThat(stored.get("data")).isEqualTo(Map.of("ticketId", "A-1", PlayerNotificationLinks.TICKET_PATH, PATH));
    }

    @Test
    void aNotificationWithoutATicketPathIsDeliveredAsStored() {
        PlayerNotificationLinks links = new PlayerNotificationLinks(mock(PublicUrls.class));
        Map<String, Object> legacy = Map.of("id", "n-1", "data", Map.of("ticketId", "A-1", "ticketUrl", "https://old.example.com/ticket/A-1"));

        assertThat(links.forDelivery(legacy)).isSameAs(legacy);
    }
}
