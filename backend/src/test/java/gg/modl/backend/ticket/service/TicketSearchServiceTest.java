package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.dto.response.PaginatedTicketsResponse;
import gg.modl.backend.ticket.repository.TicketCounts;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.repository.TicketSearchFilter;
import gg.modl.backend.ticket.repository.TicketSearchPage;
import gg.modl.backend.ticket.repository.TicketSortOption;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TicketSearchServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    private TicketSearchService ticketSearchService;

    @BeforeEach
    void setUp() {
        ticketSearchService = new TicketSearchService(ticketRepository);
    }

    @Test
    void getTicketsByPlayerLowercasesUuidBeforeQueryingRepository() {
        Server server = TestServers.server("server", "admin@example.com");
        when(ticketRepository.findByPlayer(any())).thenReturn(List.of());

        ticketSearchService.getTicketsByPlayer(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE");

        verify(ticketRepository).findByPlayer("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    }

    @Test
    void theServedPageAndTheCountsAreReported() {
        when(ticketRepository.search(any(), eq(TicketSortOption.NEWEST), eq(9), eq(10)))
            .thenReturn(new TicketSearchPage(List.of(), 3, 25, new TicketCounts(25, 4)));

        PaginatedTicketsResponse response = search(9);

        assertEquals(3, response.pagination().current());
        assertEquals(3, response.pagination().total());
        assertEquals(25, response.pagination().totalTickets());
        assertFalse(response.pagination().hasNext());
        assertTrue(response.pagination().hasPrev());
        assertEquals(25, response.open());
        assertEquals(4, response.closed());
    }

    @Test
    void anEmptyResultIsTheFirstPageWithoutNeighbors() {
        when(ticketRepository.search(any(), any(), anyInt(), anyInt()))
            .thenReturn(new TicketSearchPage(List.of(), 1, 0, new TicketCounts(0, 0)));

        PaginatedTicketsResponse response = search(4);

        assertEquals(1, response.pagination().current());
        assertFalse(response.pagination().hasNext());
        assertFalse(response.pagination().hasPrev());
    }

    @Test
    void anOverlongSearchOrTooManyFiltersAreRefused() {
        String tooLong = "x".repeat(TicketInputLimits.MAX_SEARCH_CHARACTERS + 1);
        List<String> tooMany = IntStream.rangeClosed(0, TicketInputLimits.MAX_FILTER_VALUES).mapToObj(index -> "tag" + index).toList();

        assertThrows(ValidationException.class, () -> filtered(tooLong, null));
        assertThrows(ValidationException.class, () -> filtered(null, tooMany));
        verifyNoInteractions(ticketRepository);
    }

    @Test
    void repeatedFiltersCountOnce() {
        when(ticketRepository.search(any(), any(), anyInt(), anyInt()))
            .thenReturn(new TicketSearchPage(List.of(), 1, 0, new TicketCounts(0, 0)));

        filtered("help", Collections.nCopies(TicketInputLimits.MAX_FILTER_VALUES * 2, "bug"));

        ArgumentCaptor<TicketSearchFilter> filter = ArgumentCaptor.forClass(TicketSearchFilter.class);
        verify(ticketRepository).search(filter.capture(), any(), anyInt(), anyInt());
        assertEquals(List.of("bug"), filter.getValue().labels());
    }

    private PaginatedTicketsResponse filtered(String search, List<String> labels) {
        return ticketSearchService.searchTickets(TestServers.server("server", "admin@example.com"), 1, 10, search, null, null,
            null, labels, null, null, false, "newest");
    }

    private PaginatedTicketsResponse search(int page) {
        return ticketSearchService.searchTickets(TestServers.server("server", "admin@example.com"), page, 10, null, null, null,
            null, null, null, null, false, "newest");
    }
}
