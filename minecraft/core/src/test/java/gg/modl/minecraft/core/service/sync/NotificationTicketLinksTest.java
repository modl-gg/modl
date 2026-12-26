package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.response.TicketNotice;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class NotificationTicketLinksTest {
    @Test
    void playerLinksUseTheBackendProvidedPublicUrl() {
        TicketNotice ticket = new TicketNotice("123456", "https://panel.example.com/ticket/123456?key=abc", null);

        assertEquals("https://panel.example.com/ticket/123456?key=abc", NotificationService.playerTicketUrl(ticket));
    }

    @Test
    void playersGetNoLinkWithoutAnAbsoluteBackendUrl() {
        assertNull(NotificationService.playerTicketUrl(new TicketNotice("123456", "/ticket/123456", null)));
        assertNull(NotificationService.playerTicketUrl(new TicketNotice("123456", null, null)));
    }
}
