package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.support.ImmediateUnitOfWork;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TicketMediaQueryTest {
    private final TicketMediaViews views = mock(TicketMediaViews.class);
    private final TicketMediaQuery query = new TicketMediaQuery(views, new ImmediateUnitOfWork());

    @Test
    void blankAndRepeatedIdsAreReadOnce() {
        query.of(List.of("a", " ", "b", "a"));

        verify(views).ofTickets(List.of("a", "b"));
    }

    @Test
    void noIdsReadNothing() {
        assertThat(query.of(List.of())).isEmpty();
        verify(views, never()).ofTickets(any());
    }

    @Test
    void tooManyTicketsAreRefused() {
        List<String> ids = IntStream.rangeClosed(0, TicketMediaQuery.MAX_TICKETS).mapToObj(index -> "t" + index).toList();

        BaseApplicationException refusal = assertThrows(BaseApplicationException.class, () -> query.of(ids));
        assertThat(refusal.getMachineCode()).isEqualTo("INVALID_ARGUMENT");
    }
}
