package gg.modl.backend.ticket.assignment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TicketAssigneeUtilTest {

    @Test
    void namesAreTrimmedLowercasedAndDeduplicated() {
        assertEquals(List.of("bob", "amy"), TicketAssigneeUtil.normalizeCollection(List.of(" Bob", "amy", " ", "BOB ")));
    }

    @Test
    void aNameIsNeverSplitOrReadAsACommand() {
        assertEquals(List.of("smith, amy", "none"), TicketAssigneeUtil.normalizeCollection(List.of("Smith, Amy", "none")));
    }

    @Test
    void noNamesClearTheAssignment() {
        assertEquals(List.of(), TicketAssigneeUtil.normalizeCollection(List.of()));
        assertEquals(List.of(), TicketAssigneeUtil.normalizeCollection(null));
    }

    @Test
    void duplicatesDoNotCountAgainstTheAssigneeLimit() {
        List<String> atLimit = staff(TicketAssigneeUtil.MAX_ASSIGNEES);
        List<String> withDuplicate = new ArrayList<>(atLimit);
        withDuplicate.add("STAFF0");

        assertEquals(atLimit, TicketAssigneeUtil.normalizeCollection(withDuplicate));
    }

    @Test
    void anAssignmentOverTheLimitIsRefusedInsteadOfCut() {
        ValidationException refused = assertThrows(ValidationException.class,
            () -> TicketAssigneeUtil.normalizeCollection(staff(TicketAssigneeUtil.MAX_ASSIGNEES + 1)));

        assertEquals(TicketAssigneeUtil.TOO_MANY_ASSIGNEES, refused.getMachineCode());
    }

    private static List<String> staff(int count) {
        return IntStream.range(0, count).mapToObj(index -> "staff" + index).toList();
    }
}
