package gg.modl.backend.ticket.assignment;

import static gg.modl.backend.ticket.TicketHarness.NOW;
import static gg.modl.backend.ticket.TicketHarness.reply;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffInsertOutcome;
import gg.modl.backend.staff.repository.StaffPorts;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.repository.TicketSubscription;
import gg.modl.backend.staff.service.SuperAdminStaffSynthesizer;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.dto.response.SubscriptionUpdateResponse;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;

class TicketSubscriptionServiceTest {
    private static final String EMAIL = "amy@example.com";
    private static final String OWNER_EMAIL = "admin@example.com";

    private final Server server = TestServers.server("server", OWNER_EMAIL);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void readingAMissingTicketNeverSubscribes(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.subscriptions().markTicketAsRead(server, "A-404", EMAIL);

            verify(harness.staff(), never()).subscribe(any(), any(), any());
        }
    }

    @SqlContractTest
    void readingATicketSubscribesAndMarksItRead(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket("A-1"));
            when(harness.staff().findByEmail(EMAIL)).thenReturn(Optional.of(amy()));

            harness.subscriptions().markTicketAsRead(server, "A-1", EMAIL);

            verify(harness.staff(), atLeastOnce()).subscribe(EMAIL, "A-1", NOW);
            verify(harness.staff(), atLeastOnce()).markSubscriptionRead(EMAIL, "A-1", NOW);
            verify(harness.staff(), never()).insert(any());
        }
    }

    @SqlContractTest
    void readingATicketWithNothingNewWritesNothing(DialectTarget target) {
        try (TicketHarness mocked = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            StaffRepository staff = spy(StaffPorts.on(mocked.database()).staff());
            TicketHarness harness = mocked.withStaff(staff);
            staff.insert(StaffPorts.member(EMAIL, "Amy"));
            harness.insert(ticket("A-1").replies(List.of(reply("first").build())));
            harness.subscriptions().markTicketAsRead(server, "A-1", EMAIL);
            clearInvocations(staff);

            harness.subscriptions().markTicketAsRead(server, "A-1", EMAIL);
            verify(staff, never()).markSubscriptionRead(any(), any(), any());

            harness.database().unitOfWork().write(() ->
                harness.tickets().appendReply("A-1", reply("second").created(NOW.plusSeconds(1)).build(), NOW));
            harness.subscriptions().markTicketAsRead(server, "A-1", EMAIL);
            verify(staff, atLeastOnce()).markSubscriptionRead(EMAIL, "A-1", NOW);
        }
    }

    @SqlContractTest
    void theOwnerWithoutAStaffRecordGetsOneAndIsSubscribed(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket("A-1"));
            when(harness.staff().insert(any())).thenReturn(StaffInsertOutcome.INSERTED);

            harness.subscriptions().markTicketAsRead(server, "A-1", OWNER_EMAIL);
            harness.subscriptions().ensureSubscription(server, "A-1", OWNER_EMAIL);

            verify(harness.staff(), atLeastOnce()).insert(argThat(staff -> OWNER_EMAIL.equals(staff.getEmail())
                && SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME.equals(staff.getUsername())));
            verify(harness.staff(), atLeastOnce()).subscribe(OWNER_EMAIL, "A-1", NOW);
        }
    }

    @SqlContractTest
    void anAccountThatIsNeitherStaffNorOwnerIsNeverSubscribed(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket("A-1"));

            harness.subscriptions().markTicketAsRead(server, "A-1", EMAIL);
            harness.subscriptions().ensureSubscription(server, "A-1", EMAIL);

            verify(harness.staff(), never()).insert(any());
            verify(harness.staff(), never()).subscribe(any(), any(), any());
        }
    }

    @SqlContractTest
    void updatesCountOnlyRepliesAfterTheReadCursor(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket("A-1").assignedTo(List.of("amy")).replies(List.of(
                reply("read").created(NOW.plusSeconds(1)).build(),
                reply("older").created(NOW.plusSeconds(3)).build(),
                reply("newest").created(NOW.plusSeconds(4)).build())));
            when(harness.staff().findByEmail(EMAIL)).thenReturn(Optional.of(amy()));
            when(harness.staff().findSubscriptions(EMAIL))
                .thenReturn(List.of(new TicketSubscription("A-1", NOW, NOW.plusSeconds(2))));

            List<SubscriptionUpdateResponse> updates = harness.subscriptions().getAssignedTicketUpdates(server, EMAIL, 10);

            assertEquals(1, updates.size());
            assertEquals("A-1::newest", updates.getFirst().id());
            assertEquals(1, updates.getFirst().additionalCount());
        }
    }

    @SqlContractTest
    void assignedUpdatesSkipTheAssigneesOwnReplies(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket("A-1").assignedTo(List.of("amy")).replies(List.of(
                reply("theirs").build(),
                reply("own").name("Amy").staff(true).created(NOW.plusSeconds(1)).build())));
            when(harness.staff().findByEmail(EMAIL)).thenReturn(Optional.of(amy()));

            List<SubscriptionUpdateResponse> updates = harness.subscriptions().getAssignedTicketUpdates(server, EMAIL, 10);

            assertEquals(List.of("A-1::theirs"), updates.stream().map(SubscriptionUpdateResponse::id).toList());
        }
    }

    @SqlContractTest
    void assignedUpdatesReachTheOwnerWithoutAStaffRecord(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory, new RetryInjection())) {
            harness.insert(ticket("A-1").assignedTo(List.of("admin")).replies(List.of(
                reply("theirs").build(),
                reply("own").name(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME).staff(true)
                    .created(NOW.plusSeconds(1)).build())));

            List<SubscriptionUpdateResponse> updates = harness.subscriptions().getAssignedTicketUpdates(server, OWNER_EMAIL, 10);

            assertEquals(List.of("A-1::theirs"), updates.stream().map(SubscriptionUpdateResponse::id).toList());
            assertEquals(List.of(), harness.subscriptions().getAssignedTicketUpdates(server, EMAIL, 10));
        }
    }

    private static Staff amy() {
        return Staff.builder().email(EMAIL).username("Amy").build();
    }
}
