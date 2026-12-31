package gg.modl.backend.ticket.assignment;

import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffPorts;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import gg.modl.proto.modl.v1.PanelResource;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class TicketAssignmentServiceTest {
    private static final String OWNER_EMAIL = "admin@example.com";
    private static final String EMAIL = "amy@example.com";

    private final Server server = TestServers.server("Demo", OWNER_EMAIL);
    private final TicketChangeAuthorizer authorizer = mock(TicketChangeAuthorizer.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void assigningOneselfKeepsTheOtherAssigneesAndIsWrittenOnce(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1").assignedTo(List.of("bob")));
            TicketAssignmentService service = harness.assignments(authorizer);

            assertEquals(Set.of("amy", "bob"), Set.copyOf(service.assignSelf(server, "A-1", EMAIL)));
            verify(harness.auditor(), atLeastOnce()).recordStaffAction(server, EMAIL, "Updated ticket A-1 (assignees)");
            verify(harness.realtime(), times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, "A-1");

            service.assignSelf(server, "A-1", EMAIL);
            verify(harness.realtime(), times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, "A-1");

            assertEquals(List.of("bob"), service.unassignSelf(server, "A-1", EMAIL));
            assertEquals(List.of("bob"), harness.stored("A-1").getAssignedTo());
        }
    }

    @SqlContractTest
    void everyStaffNameAndTheOwnerCanBePicked(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            TicketAssignmentService service = harness.assignments(authorizer);
            harness.insert(ticket("A-1"));

            assertEquals(List.of("Admin", "Amy"), names(service));

            service.assignSelf(server, "A-1", OWNER_EMAIL);
            assertEquals(List.of("Admin", "Amy"), names(service));
        }
    }

    @SqlContractTest
    void removingAnAssignmentOneDoesNotHoldChangesNothing(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1").assignedTo(List.of("bob")));

            assertEquals(List.of("bob"), harness.assignments(authorizer).unassignSelf(server, "A-1", EMAIL));

            verifyNoInteractions(harness.auditor(), harness.realtime());
        }
    }

    @SqlContractTest
    void theOwnerIsAssignedUnderTheirNewStaffRecordAndAnyoneElseIsRefused(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            TicketAssignmentService service = harness.assignments(authorizer);

            assertEquals(List.of("admin"), service.assignSelf(server, "A-1", OWNER_EMAIL));
            assertEquals("Admin", harness.staff().findByEmail(OWNER_EMAIL).map(Staff::getUsername).orElseThrow());
            assertThrows(ForbiddenException.class, () -> service.assignSelf(server, "A-1", "gone@example.com"));
        }
    }

    @SqlContractTest
    void theAssignmentPermissionIsRequiredBeforeAnythingIsWritten(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            doThrow(new ForbiddenException("denied")).when(authorizer)
                .requirePermitted(server, EMAIL, Set.of(TicketChange.ASSIGNMENT));

            assertThrows(ForbiddenException.class, () -> harness.assignments(authorizer).assignSelf(server, "A-1", EMAIL));

            assertEquals(List.of(), harness.stored("A-1").getAssignedTo());
            verifyNoInteractions(harness.auditor());
        }
    }

    @SqlContractTest
    void aFullTicketAndAMissingTicketAreRefused(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1").assignedTo(
                IntStream.range(0, TicketAssigneeUtil.MAX_ASSIGNEES).mapToObj(index -> "staff" + index).toList()));
            TicketAssignmentService service = harness.assignments(authorizer);

            ValidationException refused = assertThrows(ValidationException.class, () -> service.assignSelf(server, "A-1", EMAIL));

            assertEquals(TicketAssigneeUtil.TOO_MANY_ASSIGNEES, refused.getMachineCode());
            assertThrows(ResourceNotFoundException.class, () -> service.assignSelf(server, "A-404", EMAIL));
        }
    }

    private List<String> names(TicketAssignmentService service) {
        return service.assignableStaff(server).stream().map(AssignableStaff::name).toList();
    }

    private TicketHarness start(DialectTarget target) {
        TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection());
        StaffRepository staff = StaffPorts.on(harness.database()).staff();
        staff.insert(StaffPorts.member(EMAIL, "Amy"));
        return harness.withStaff(staff);
    }
}
