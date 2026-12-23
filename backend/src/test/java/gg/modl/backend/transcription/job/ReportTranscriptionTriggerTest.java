package gg.modl.backend.transcription.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReportTranscriptionTriggerTest {
    private static final Server SERVER = TestServers.server("server", "owner@example.com");
    private static final String STAFF = "staff@example.com";
    private static final String ROLE = "moderator";
    private static final String REPORTER = "00000000-0000-4000-8000-000000000002";

    private final AIModerationSettingsService moderation = mock(AIModerationSettingsService.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketMediaRepository media = mock(TicketMediaRepository.class);
    private final TranscriptionJobs jobs = mock(TranscriptionJobs.class);
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final ReportTranscriptionTrigger trigger = new ReportTranscriptionTrigger(moderation, tickets, media, jobs, roles, permissions,
        new ImmediateUnitOfWork());

    @BeforeEach
    void report() {
        when(tickets.findById("ticket")).thenReturn(Optional.of(ticket(TicketStatus.OPEN)));
        when(media.listByTicket("ticket")).thenReturn(List.of(new TicketMedia("ticket", MediaKind.VOICE, "clip", Instant.EPOCH),
            new TicketMedia("ticket", MediaKind.REPLAY, "replay", Instant.EPOCH)));
        when(roles.panelPerformer(SERVER, STAFF)).thenReturn(new RoleAuthorization.PerformerAuthority(STAFF, ROLE, false, true));
        when(permissions.hasPermission(SERVER, ROLE, PermissionService.PUNISHMENT_VIEW)).thenReturn(true);
        when(permissions.hasPermission(SERVER, ROLE, PermissionService.VOICE_LISTEN)).thenReturn(true);
    }

    @Test
    void automaticModeQueuesTheReportsVoiceClipsWhenTheyArrive() {
        mode(ReportTranscriptionMode.AUTO);

        trigger.reportChanged(SERVER, ticket(TicketStatus.OPEN));

        verify(jobs).requestAutomatic(List.of("clip"), TranscriptionRequester.REPORT, REPORTER);
    }

    @Test
    void onOpenModeWaitsForAStaffMemberWhoMayListen() {
        mode(ReportTranscriptionMode.ON_OPEN);

        trigger.reportChanged(SERVER, ticket(TicketStatus.OPEN));
        verify(jobs, never()).requestAutomatic(any(), any(), any());

        trigger.reportOpened(SERVER, STAFF, "ticket");
        verify(jobs).requestAutomatic(List.of("clip"), TranscriptionRequester.ON_OPEN, REPORTER);
    }

    @Test
    void staffWhoMayNotListenOpenNothing() {
        mode(ReportTranscriptionMode.ON_OPEN);
        when(permissions.hasPermission(SERVER, ROLE, PermissionService.VOICE_LISTEN)).thenReturn(false);
        when(roles.panelPerformer(SERVER, null)).thenReturn(RoleAuthorization.PerformerAuthority.unidentified());

        trigger.reportOpened(SERVER, STAFF, "ticket");
        trigger.reportOpened(SERVER, null, "ticket");

        verify(jobs, never()).requestAutomatic(any(), any(), any());
    }

    @Test
    void offModeAndClosedReportsQueueNothing() {
        mode(ReportTranscriptionMode.OFF);
        trigger.reportChanged(SERVER, ticket(TicketStatus.OPEN));
        trigger.reportOpened(SERVER, STAFF, "ticket");

        mode(ReportTranscriptionMode.AUTO);
        trigger.reportChanged(SERVER, ticket(TicketStatus.CLOSED));
        when(tickets.findById(anyString())).thenReturn(Optional.of(ticket(TicketStatus.CLOSED)));
        trigger.reportOpened(SERVER, STAFF, "ticket");

        verify(jobs, never()).requestAutomatic(any(), any(), any());
    }

    private void mode(ReportTranscriptionMode mode) {
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(AIModerationSettings.builder().reportTranscription(mode).build());
    }

    private static Ticket ticket(TicketStatus status) {
        Ticket ticket = Ticket.builder().id("ticket").type(TicketCategory.PLAYER).creatorUuid(REPORTER).build();
        ticket.applyLifecycleStatus(status);
        return ticket;
    }
}
