package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlayerTicketVisibilityTest {
    private final AutomodTicketIndex automodTickets = mock(AutomodTicketIndex.class);
    private final PlayerTicketVisibility visibility = new PlayerTicketVisibility(automodTickets);

    @Test
    void hiddenAutomatedAndAutomodTicketsStayInvisible() {
        Ticket visible = ticket("SUPPORT-1").build();
        Ticket hidden = ticket("SUPPORT-2").hidden(true).build();
        Ticket automated = ticket("PLAYER-3").data(Map.of(Ticket.AUTOMATED_SOURCE, "Anti-cheat")).build();
        Ticket automod = ticket("CHAT-4").type(TicketCategory.CHAT).build();
        when(automodTickets.automodAmong(List.of(visible, automod))).thenReturn(Set.of("CHAT-4"));

        assertThat(visibility.visibleToPlayer(List.of(visible, hidden, automated, automod))).containsExactly(visible);
        verify(automodTickets).automodAmong(List.of(visible, automod));
    }

    @Test
    void aHiddenTicketIsDecidedWithoutAskingForAutomodTickets() {
        assertThat(visibility.visibleToPlayer(ticket("SUPPORT-1").hidden(true).build())).isFalse();
        assertThat(PlayerTicketVisibility.linkable(ticket("SUPPORT-1").hidden(true).build())).isFalse();
        verifyNoInteractions(automodTickets);
    }

    private static Ticket.TicketBuilder ticket(String id) {
        return Ticket.builder().id(id).type(TicketCategory.SUPPORT);
    }
}
