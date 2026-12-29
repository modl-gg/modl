package gg.modl.backend.transcription.transcript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.access.MediaAccessKind;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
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
import gg.modl.backend.voice.service.VoiceClipSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceTranscriptServiceTest {
    private static final String STAFF = "mod@example.com";
    private static final String ROLE = "moderator";
    private static final VoiceClip CLIP = VoiceClip.builder().id("clip").targetUuid(VoiceTestClips.TARGET)
        .status(MediaStatus.COMPLETE).trackCount(2).sha256("a".repeat(64)).createdAt(Instant.EPOCH).build();

    private final Server server = TestServers.server("server", "owner@example.com");
    private final ClipTranscripts transcripts = mock(ClipTranscripts.class);
    private final TranscriptionJobs jobs = mock(TranscriptionJobs.class);
    private final VoiceClipRepository clips = mock(VoiceClipRepository.class);
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final IssuerNameResolver issuerNames = mock(IssuerNameResolver.class);
    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final MediaAccessLog accessLog = mock(MediaAccessLog.class);
    private final VoiceTranscriptService service = new VoiceTranscriptService(transcripts, jobs, clips, accessLog, roles,
        permissions, issuerNames, settings, new ImmediateUnitOfWork());

    @BeforeEach
    void setUp() {
        when(roles.panelPerformer(server, STAFF)).thenReturn(new RoleAuthorization.PerformerAuthority(STAFF, ROLE, false, true));
        when(issuerNames.panelIssuer(server, STAFF)).thenReturn(PunishmentIssuer.staff("Mod", "staff-1"));
        when(clips.findById("clip")).thenReturn(Optional.of(CLIP));
        when(transcripts.find("clip")).thenReturn(Optional.of(snapshot(new ClipTranscription("clip", List.of(), List.of()))));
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

    @Test
    void readingAndRequestingATranscriptAreBothRecordedAsAccess() {
        when(permissions.hasPermission(server, ROLE, PermissionService.TICKET_REPLY_ALL)).thenReturn(true);
        when(transcripts.find("clip")).thenReturn(Optional.of(snapshot(transcribed())));

        service.read(server, STAFF, "clip");
        verify(accessLog).record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.TRANSCRIPT);

        service.transcribe(server, STAFF, "clip", false);
        verify(accessLog, times(2)).record(server, STAFF, MediaKind.VOICE, "clip", MediaAccessKind.TRANSCRIPT);
    }

    @Test
    void aClipWithoutATranscriptRecordsNoAccess() {
        when(permissions.hasPermission(server, ROLE, PermissionService.TICKET_REPLY_ALL)).thenReturn(true);

        service.read(server, STAFF, "clip");
        service.transcribe(server, STAFF, "clip", false);

        verifyNoInteractions(accessLog);
    }

    @Test
    void theTranscriptNamesTheRevisionOfTheClipItWasReadWith() {
        VoiceTranscriptService.TranscriptView view = service.read(server, STAFF, "clip");

        assertThat(view.clip().revision()).isEqualTo("a".repeat(64));
        assertThat(view.clip().trackCount()).isEqualTo(2);
    }

    private static VoiceClipSnapshot<ClipTranscription> snapshot(ClipTranscription transcription) {
        return new VoiceClipSnapshot<>(CLIP, List.of(), transcription);
    }

    private static ClipTranscription transcribed() {
        return new ClipTranscription("clip", List.of(new VoiceTranscript("clip", 0, "speaches", "whisper", "en", true, true, false, true,
            List.of(new TranscriptLine(0, 0, 500, "words", 0.1, false, false)), Instant.EPOCH)), List.of());
    }
}
