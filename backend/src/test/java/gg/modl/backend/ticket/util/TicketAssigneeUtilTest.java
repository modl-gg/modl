package gg.modl.backend.ticket.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class TicketAssigneeUtilTest {

    @Test
    void anAssignmentIsSplitTrimmedLowercasedAndDeduplicated() {
        assertEquals(List.of("bob", "amy"), TicketAssigneeUtil.normalizeAssignment(" Bob,amy, BOB "));
    }

    @Test
    void noneClearsTheAssignment() {
        assertEquals(List.of(), TicketAssigneeUtil.normalizeAssignment("none"));
        assertEquals(List.of(), TicketAssigneeUtil.normalizeAssignment("NONE"));
    }
}
