package gg.modl.backend.staff.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffPorts;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.proto.modl.v1.PanelResource;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class UnicodeAssigneeKeysContractTest {
    private static final String UNICODE_KEY = "élodie";
    private static final String CURRENT_KEY = "Élodie";

    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void anAssignmentUnderTheUnicodeKeyMovesToTheStaffMembersKeyOnce(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            StaffRepository staff = staff(harness, "Élodie", "Bob");
            harness.insert(
                TicketHarness.ticket("OLD").assignedTo(List.of(UNICODE_KEY, "bob")),
                TicketHarness.ticket("BOTH").assignedTo(List.of(UNICODE_KEY, CURRENT_KEY)),
                TicketHarness.ticket("OTHER").assignedTo(List.of("bob", "zoë")));
            UnicodeAssigneeKeys keys = keys(harness, staff);

            keys.replaceAfterCommit();
            keys.replaceAfterCommit();

            assertThat(harness.stored("OLD").getAssignedTo()).containsExactlyInAnyOrder("bob", CURRENT_KEY);
            assertThat(harness.stored("BOTH").getAssignedTo()).containsExactly(CURRENT_KEY);
            assertThat(harness.stored("OTHER").getAssignedTo()).containsExactlyInAnyOrder("bob", "zoë");
            verify(harness.realtime(), times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS);
        }
    }

    @SqlContractTest
    void aKeyThatAnotherStaffMemberOwnsStaysWithThem(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            StaffRepository staff = staff(harness, "Élodie", "élodie");
            harness.insert(TicketHarness.ticket("OLD").assignedTo(List.of(UNICODE_KEY)));

            keys(harness, staff).replaceAfterCommit();

            assertThat(harness.stored("OLD").getAssignedTo()).containsExactly(UNICODE_KEY);
            verify(harness.realtime(), never()).invalidatePanel(any(), any());
        }
    }

    @SqlContractTest
    void aKeyThatTwoStaffMembersCouldHaveUsedIsGivenToNeither(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            StaffRepository staff = staff(harness, "ÉloÏse", "éloÏse");
            harness.insert(TicketHarness.ticket("OLD").assignedTo(List.of("éloïse")));

            keys(harness, staff).replaceAfterCommit();

            assertThat(harness.stored("OLD").getAssignedTo()).containsExactly("éloïse");
        }
    }

    private TicketHarness start(DialectTarget target) {
        return TicketHarness.start(target, dataDirectory, new RetryInjection());
    }

    private static StaffRepository staff(TicketHarness harness, String... usernames) {
        StaffRepository staff = StaffPorts.on(harness.database()).staff();
        for (int index = 0; index < usernames.length; index++) {
            staff.insert(StaffPorts.member("staff-" + index + "@example.com", usernames[index]));
        }
        return staff;
    }

    private UnicodeAssigneeKeys keys(TicketHarness harness, StaffRepository staff) {
        InstanceContext instance = mock(InstanceContext.class);
        when(instance.instance()).thenReturn(server);
        ScheduledDatabaseJobs jobs = mock(ScheduledDatabaseJobs.class);
        when(jobs.run(anyString(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        });
        return new UnicodeAssigneeKeys(staff, harness.tickets(), harness.panelInvalidation(), instance, jobs,
            harness.database().unitOfWork());
    }
}
