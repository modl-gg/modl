package gg.modl.backend.transcription.transcript;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.transcription.job.TranscriptionJobs;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceTranscriptServiceTest {
    private static final String STAFF = "mod@example.com";
    private static final String ROLE = "moderator";

    private final Server server = TestServers.server("server", "owner@example.com");
    private final ClipTranscripts transcripts = mock(ClipTranscripts.class);
    private final TranscriptionJobs jobs = mock(TranscriptionJobs.class);
    private final VoiceClipRepository clips = mock(VoiceClipRepository.class);
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final IssuerNameResolver issuerNames = mock(IssuerNameResolver.class);
    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final VoiceTranscriptService service = new VoiceTranscriptService(transcripts, jobs, clips, mock(MediaAccessLog.class), roles,
        permissions, issuerNames, settings, new ImmediateUnitOfWork());

    @BeforeEach
    void setUp() {
        when(roles.panelPerformer(server, STAFF)).thenReturn(new RoleAuthorization.PerformerAuthority(STAFF, ROLE, false, true));
        when(issuerNames.panelIssuer(server, STAFF)).thenReturn(PunishmentIssuer.staff("Mod", "staff-1"));
        when(clips.findById("clip")).thenReturn(Optional.of(VoiceClip.builder().id("clip").targetUuid(VoiceTestClips.TARGET)
            .status(MediaStatus.COMPLETE).trackCount(2).createdAt(Instant.EPOCH).build()));
        when(transcripts.of("clip")).thenReturn(ClipTranscription.none("clip"));
        when(settings.usable()).thenReturn(Optional.empty());
    }

    @Test
    void staffWhoMayReplyToTicketsRequestATranscript() {
        when(permissions.hasPermission(server, ROLE, PermissionService.TICKET_REPLY_ALL)).thenReturn(true);

        service.transcribe(server, STAFF, "clip", true);

        verify(jobs).requestManual("clip", "staff-1", true);
    }

    @Test
    void listeningAloneDoesNotAllowATranscriptionRequest() {
        when(permissions.hasPermission(server, ROLE, PermissionService.VOICE_LISTEN)).thenReturn(true);

        assertThatThrownBy(() -> service.transcribe(server, STAFF, "clip", false)).isInstanceOf(ForbiddenException.class);

        verify(jobs, never()).requestManual(any(), any(), anyBoolean());
    }
}
