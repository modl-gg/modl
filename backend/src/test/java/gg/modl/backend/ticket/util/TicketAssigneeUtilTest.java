package gg.modl.backend.ticket.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.List;
import java.util.stream.IntStream;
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

    @Test
    void theAssigneeLimitIsKeptWhole() {
        List<String> atLimit = staff(TicketAssigneeUtil.MAX_ASSIGNEES);

        assertEquals(atLimit, TicketAssigneeUtil.normalizeAssignment(String.join(",", atLimit)));
        assertEquals(atLimit, TicketAssigneeUtil.normalizeCollection(atLimit));
    }

    @Test
    void duplicatesDoNotCountAgainstTheAssigneeLimit() {
        List<String> atLimit = staff(TicketAssigneeUtil.MAX_ASSIGNEES);
        String withDuplicate = String.join(",", atLimit) + ",STAFF0";

        assertEquals(atLimit, TicketAssigneeUtil.normalizeAssignment(withDuplicate));
    }

    @Test
    void anAssignmentOverTheLimitIsRefusedInsteadOfCut() {
        List<String> overLimit = staff(TicketAssigneeUtil.MAX_ASSIGNEES + 1);

        ValidationException csv = assertThrows(ValidationException.class,
            () -> TicketAssigneeUtil.normalizeAssignment(String.join(",", overLimit)));
        ValidationException collection = assertThrows(ValidationException.class,
            () -> TicketAssigneeUtil.normalizeCollection(overLimit));

        assertEquals(TicketAssigneeUtil.TOO_MANY_ASSIGNEES, csv.getMachineCode());
        assertEquals(TicketAssigneeUtil.TOO_MANY_ASSIGNEES, collection.getMachineCode());
    }

    private static List<String> staff(int count) {
        return IntStream.range(0, count).mapToObj(index -> "staff" + index).toList();
    }
}
