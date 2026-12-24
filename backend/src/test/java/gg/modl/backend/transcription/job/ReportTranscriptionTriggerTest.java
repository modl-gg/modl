package gg.modl.backend.transcription.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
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
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.service.AutomodTicketIndex;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReportTranscriptionTriggerTest {
    private static final Server SERVER = TestServers.server("server", "owner@example.com");
    private static final String STAFF = "staff@example.com";
    private static final String ROLE = "moderator";
    private static final String REPORTER = "00000000-0000-4000-8000-000000000002";

    private final AIModerationSettingsService moderation = mock(AIModerationSettingsService.class);
    private final TicketMediaRepository media = mock(TicketMediaRepository.class);
    private final TranscriptionJobs jobs = mock(TranscriptionJobs.class);
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final DeferredReportTranscription deferred = spy(new DeferredReportTranscription(jobs, roles, permissions,
        mock(ScheduledDatabaseJobs.class)));
    private final AutomodTicketIndex automodTickets = mock(AutomodTicketIndex.class);
    private final ReportTranscriptionTrigger trigger = new ReportTranscriptionTrigger(moderation, media, jobs, deferred,
        automodTickets, new ImmediateUnitOfWork());
    private static final List<TicketMediaView> MEDIA = List.of(view(MediaKind.VOICE, "clip"), view(MediaKind.REPLAY, "replay"));

    @BeforeEach
    void report() {
        when(jobs.awaitingTranscription(List.of("clip"))).thenReturn(List.of("clip"));
        when(media.listByTicket("ticket")).thenReturn(List.of(new TicketMedia("ticket", MediaKind.VOICE, "clip", Instant.EPOCH),
            new TicketMedia("ticket", MediaKind.REPLAY, "replay", Instant.EPOCH)));
        when(roles.panelPerformer(SERVER, STAFF)).thenReturn(new RoleAuthorization.PerformerAuthority(STAFF, ROLE, false, true));
        when(roles.panelPerformer(SERVER, null)).thenReturn(RoleAuthorization.PerformerAuthority.unidentified());
        when(permissions.hasPermission(SERVER, ROLE, PermissionService.PUNISHMENT_VIEW)).thenReturn(true);
        when(permissions.hasPermission(SERVER, ROLE, PermissionService.VOICE_LISTEN)).thenReturn(true);
        doAnswer(call -> {
            deferred.requestOnOpen(call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3), call.getArgument(4));
            return null;
        }).when(deferred).opened(any(), any(), any(), any(), any());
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

        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), MEDIA);
        verify(deferred).opened(SERVER, STAFF, REPORTER, List.of("clip"), ReportTranscriptionMode.ON_OPEN);
        verify(jobs).requestAutomatic(List.of("clip"), TranscriptionRequester.ON_OPEN, REPORTER);
    }

    @Test
    void automodTicketsNeverUseTheReportBudget() {
        when(automodTickets.automodAmong(any())).thenReturn(Set.of("ticket"));

        mode(ReportTranscriptionMode.AUTO);
        trigger.reportChanged(SERVER, ticket(TicketStatus.OPEN));
        mode(ReportTranscriptionMode.ON_OPEN);
        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), MEDIA);

        verify(jobs, never()).requestAutomatic(any(), any(), any());
        verify(deferred, never()).opened(any(), any(), any(), any(), any());
    }

    @Test
    void openingAReportWhoseClipsAreAllQueuedWritesNothing() {
        mode(ReportTranscriptionMode.ON_OPEN);
        when(jobs.awaitingTranscription(List.of("clip"))).thenReturn(List.of());

        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), MEDIA);

        verify(jobs, never()).requestAutomatic(any(), any(), any());
    }

    @Test
    void openingAReportWithoutVoiceHandsNothingOff() {
        mode(ReportTranscriptionMode.ON_OPEN);

        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), List.of(view(MediaKind.REPLAY, "replay")));

        verify(deferred, never()).opened(any(), any(), any(), any(), any());
        verify(moderation, never()).getAIModerationSettings(any());
    }

    @Test
    void openingAReportInOffModeOrWithOnlyUnfinishedClipsHandsNothingOff() {
        mode(ReportTranscriptionMode.OFF);
        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), MEDIA);

        mode(ReportTranscriptionMode.ON_OPEN);
        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN),
            List.of(new TicketMediaView(MediaKind.VOICE, "clip", MediaStatus.PENDING, null, 0, 0, Instant.EPOCH)));

        verify(deferred, never()).opened(any(), any(), any(), any(), any());
    }

    @Test
    void staffWhoMayNotListenOpenNothing() {
        mode(ReportTranscriptionMode.ON_OPEN);
        when(permissions.hasPermission(SERVER, ROLE, PermissionService.VOICE_LISTEN)).thenReturn(false);

        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), MEDIA);
        trigger.reportOpened(SERVER, null, ticket(TicketStatus.OPEN), MEDIA);

        verify(jobs, never()).awaitingTranscription(any());
        verify(jobs, never()).requestAutomatic(any(), any(), any());
    }

    @Test
    void offModeAndClosedReportsQueueNothing() {
        mode(ReportTranscriptionMode.OFF);
        trigger.reportChanged(SERVER, ticket(TicketStatus.OPEN));
        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.OPEN), MEDIA);

        mode(ReportTranscriptionMode.AUTO);
        trigger.reportChanged(SERVER, ticket(TicketStatus.CLOSED));
        trigger.reportOpened(SERVER, STAFF, ticket(TicketStatus.CLOSED), MEDIA);

        verify(jobs, never()).requestAutomatic(any(), any(), any());
    }

    private void mode(ReportTranscriptionMode mode) {
        when(moderation.getAIModerationSettings(SERVER)).thenReturn(AIModerationSettings.builder().reportTranscription(mode).build());
    }

    private static TicketMediaView view(MediaKind kind, String id) {
        return new TicketMediaView(kind, id, MediaStatus.COMPLETE, null, 1000, 1, Instant.EPOCH);
    }

    private static Ticket ticket(TicketStatus status) {
        Ticket ticket = Ticket.builder().id("ticket").type(TicketCategory.PLAYER).creatorUuid(REPORTER).build();
        ticket.applyLifecycleStatus(status);
        return ticket;
    }
}
