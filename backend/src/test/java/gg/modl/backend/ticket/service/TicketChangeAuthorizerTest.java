package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.RoleAuthorization.PerformerAuthority;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.dto.request.AddNoteRequest;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.dto.request.BulkTicketUpdateRequest;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketChangeAuthorizerTest {
    private static final String EMAIL = "helper@example.com";

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final TicketChangeAuthorizer authorizer = new TicketChangeAuthorizer(roles, permissions);

    @BeforeEach
    void aReplierWithoutTicketManagement() {
        when(roles.panelPerformer(server, EMAIL)).thenReturn(new PerformerAuthority(EMAIL, "helper", false, true));
        when(permissions.hasPermission(server, "helper", PermissionService.TICKET_REPLY_ALL)).thenReturn(true);
    }

    @Test
    void aReplyNeedsNoExtraPermission() {
        assertThatCode(() -> authorizer.requirePermitted(server, EMAIL,
            TicketChange.requestedBy(new UpdateTicketRequest(null, null, null, null, null, null, List.of("helper"), new TicketAuthor("Mod", null))))).doesNotThrowAnyException();
    }

    @Test
    void closingAndHidingNeedTheirOwnPermissions() {
        List<UpdateTicketRequest> changes = List.of(
            new UpdateTicketRequest("closed", null, null, null, null, null, null, new TicketAuthor("Mod", null)),
            new UpdateTicketRequest(null, true, null, null, null, null, null, new TicketAuthor("Mod", null)),
            new UpdateTicketRequest(null, null, null, null, null, true, null, new TicketAuthor("Mod", null)));

        for (UpdateTicketRequest change : changes) {
            assertThatThrownBy(() -> authorizer.requirePermitted(server, EMAIL, TicketChange.requestedBy(change))).isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    void anInternalNoteNeedsTheNotePermissionWhichReplyingDoesNotImply() {
        UpdateTicketRequest withNote = new UpdateTicketRequest(null, null, null,
            new AddNoteRequest("internal", null), null, null, null, new TicketAuthor("Mod", null));

        assertThat(TicketChange.requestedBy(withNote)).containsExactly(TicketChange.NOTE);
        assertThatThrownBy(() -> authorizer.requirePermitted(server, EMAIL, TicketChange.requestedBy(withNote)))
            .isInstanceOf(ForbiddenException.class);

        when(permissions.hasPermission(server, "helper", PermissionService.TICKET_REPLY_ALL_NOTES)).thenReturn(true);
        assertThatCode(() -> authorizer.requirePermitted(server, EMAIL, TicketChange.requestedBy(withNote)))
            .doesNotThrowAnyException();
    }

    @Test
    void aNoteTakerWithoutTheReplyPermissionMayAddNotesButNotReplyAssignOrEditDetails() {
        String noteTaker = "notes@example.com";
        when(roles.panelPerformer(server, noteTaker)).thenReturn(new PerformerAuthority(noteTaker, "notes", false, true));
        when(permissions.hasPermission(server, "notes", PermissionService.TICKET_REPLY_ALL_NOTES)).thenReturn(true);
        UpdateTicketRequest withNote = new UpdateTicketRequest(null, null, null,
            new AddNoteRequest("internal", null), null, null, null, new TicketAuthor("Mod", null));
        List<UpdateTicketRequest> replierChanges = List.of(
            new UpdateTicketRequest(null, null, new AddReplyRequest(new TicketAuthor("Notes", null), "hello", null, null, null), null, null, null, null, new TicketAuthor("Mod", null)),
            new UpdateTicketRequest(null, null, null, null, null, null, List.of("notes"), new TicketAuthor("Mod", null)),
            new UpdateTicketRequest(null, null, null, null, Map.of("priority", "high"), null, null, new TicketAuthor("Mod", null)));

        assertThatCode(() -> authorizer.requirePermitted(server, noteTaker, TicketChange.requestedBy(withNote)))
            .doesNotThrowAnyException();
        for (UpdateTicketRequest change : replierChanges) {
            assertThatThrownBy(() -> authorizer.requirePermitted(server, noteTaker, TicketChange.requestedBy(change)))
                .isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    void bulkHidingAndLabellingNeedTheirOwnPermissions() {
        when(permissions.hasPermission(server, "helper", PermissionService.TICKET_CLOSE_ALL)).thenReturn(true);

        assertThatCode(() -> authorizer.requirePermitted(server, EMAIL,
            TicketChange.requestedBy(new BulkTicketUpdateRequest(List.of("T-1"), true, null, null, null, null)))).doesNotThrowAnyException();
        assertThatThrownBy(() -> authorizer.requirePermitted(server, EMAIL,
            TicketChange.requestedBy(new BulkTicketUpdateRequest(List.of("T-1"), null, null, null, null, true)))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> authorizer.requirePermitted(server, EMAIL,
            TicketChange.requestedBy(new BulkTicketUpdateRequest(List.of("T-1"), null, null, List.of("spam"), null, null)))).isInstanceOf(ForbiddenException.class);

        when(permissions.hasPermission(server, "helper", PermissionService.TICKET_MANAGE_TAGS)).thenReturn(true);
        assertThatCode(() -> authorizer.requirePermitted(server, EMAIL,
            TicketChange.requestedBy(new BulkTicketUpdateRequest(List.of("T-1"), null, List.of("spam"), null, null, null)))).doesNotThrowAnyException();
    }

    @Test
    void anEmptyAssigneeListIsAnAssignmentChange() {
        assertThat(TicketChange.requestedBy(new BulkTicketUpdateRequest(List.of("T-1"), null, null, null, List.of(), null)))
            .containsExactly(TicketChange.ASSIGNMENT);
        assertThat(TicketChange.requestedBy(new BulkTicketUpdateRequest(List.of("T-1"), null, null, null, null, null))).isEmpty();
    }

    @Test
    void anUnidentifiedCallerIsRefused() {
        when(roles.panelPerformer(server, "gone@example.com")).thenReturn(PerformerAuthority.unidentified());

        assertThatThrownBy(() -> authorizer.requirePermitted(server, "gone@example.com", Set.of(TicketChange.REPLY)))
            .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void bulkAssignmentNeedsTheReplyPermissionLikeASingleAssignment() {
        String closer = "closer@example.com";
        when(roles.panelPerformer(server, closer)).thenReturn(new PerformerAuthority(closer, "closer", false, true));
        when(permissions.hasPermission(server, "closer", PermissionService.TICKET_CLOSE_ALL)).thenReturn(true);
        BulkTicketUpdateRequest assignment = new BulkTicketUpdateRequest(List.of("T-1"), null, null, null, List.of("bob"), null);

        assertThat(TicketChange.requestedBy(assignment)).containsExactly(TicketChange.ASSIGNMENT);
        assertThatThrownBy(() -> authorizer.requirePermitted(server, closer, TicketChange.requestedBy(assignment)))
            .isInstanceOf(ForbiddenException.class);
        assertThatCode(() -> authorizer.requirePermitted(server, EMAIL, TicketChange.requestedBy(assignment)))
            .doesNotThrowAnyException();
    }
}
