package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.serverkey.repository.ServerKeyRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceLabelVerdict;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipLabelRepository;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceClipStaffServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final Server server = TestServers.server("server", "owner@example.com");
    private VoiceClipRepository clips;
    private VoiceClipLabelRepository labels;
    private MediaDeletionService deletions;
    private PanelActionAuditor auditor;
    private VoiceClipStaffService service;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        deletions = mock(MediaDeletionService.class);
        auditor = mock(PanelActionAuditor.class);
        AuditActors actors = mock(AuditActors.class);
        when(actors.account(server, "mod@example.com")).thenReturn(AuditActor.named("Mod"));
        ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
        labels = mock(VoiceClipLabelRepository.class);
        service = new VoiceClipStaffService(clips, new VoiceClipSnapshots(clips, unitOfWork), labels, mock(VoiceClipService.class),
            mock(VoicePlayerNames.class), mock(ServerKeyRepository.class), mock(MediaAccessLog.class), deletions, auditor, actors,
            unitOfWork, new MutableClock(NOW));
    }

    @Test
    void aKeptClipCannotBeDeleted() {
        when(clips.lockForDeletion(List.of("clip"))).thenReturn(List.of(clip().preservedAt(NOW).preservedBy("Owner")
            .preservedReason("appeal").build()));

        assertThatThrownBy(() -> service.delete(server, "mod@example.com", "clip", "cleanup"))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_PRESERVED);

        verify(deletions, never()).delete(any(), any(), anyList());
        verify(auditor, never()).recordModerationAction(any(), any(), anyString());
    }

    @Test
    void aClipThatIsNotKeptIsDeletedAndAudited() {
        when(clips.lockForDeletion(List.of("clip"))).thenReturn(List.of(clip().build()));
        when(deletions.delete(server, MediaKind.VOICE, List.of("clip"))).thenReturn(1L);

        service.delete(server, "mod@example.com", "clip", "cleanup");

        verify(auditor).recordModerationAction(eq(server), eq("mod@example.com"), anyString());
    }

    @Test
    void anActionWhoseAuditEntryFailsIsRefused() {
        VoiceClip open = clip().build();
        VoiceClip kept = clip().preservedAt(NOW).preservedBy("Owner").preservedReason("appeal").build();
        when(clips.findById("clip")).thenReturn(Optional.of(open)).thenReturn(Optional.of(kept));
        when(clips.setPreserved(eq("clip"), any(), any(), any())).thenReturn(true);
        when(clips.lockForDeletion(List.of("clip"))).thenReturn(List.of(open));
        when(deletions.delete(server, MediaKind.VOICE, List.of("clip"))).thenReturn(1L);
        doThrow(new IllegalStateException("audit down")).when(auditor).recordModerationAction(any(), any(), anyString());

        assertThatThrownBy(() -> service.preserve(server, "mod@example.com", "clip", "appeal")).hasMessage("audit down");
        assertThatThrownBy(() -> service.release(server, "mod@example.com", "clip", "done")).hasMessage("audit down");
        assertThatThrownBy(() -> service.delete(server, "mod@example.com", "clip", "cleanup")).hasMessage("audit down");
    }

    @Test
    void theDetailsOfAClipRewrittenBetweenTheirReadsAreReadAgain() {
        VoiceClip before = clip().sha256("a".repeat(64)).trackCount(3).build();
        VoiceClip after = clip().sha256("b".repeat(64)).trackCount(2).build();
        VoiceClipSpeaker targetTrack = new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500);
        VoiceClipSpeaker movedTrack = new VoiceClipSpeaker(1, VoiceTestClips.BYSTANDER, VoiceSpeakerRole.CONTEXT, 500);
        VoiceClipLabel movedLabel = new VoiceClipLabel("clip", 1, VoiceLabelVerdict.CLEAN, "music", "Mod", NOW);
        when(clips.findByIds(List.of("clip"))).thenReturn(List.of(before)).thenReturn(List.of(after));
        when(clips.speakersOf(List.of("clip")))
            .thenReturn(Map.of("clip", List.of(targetTrack, new VoiceClipSpeaker(1, VoiceTestClips.REPORTER, VoiceSpeakerRole.REPORTER, 500),
                new VoiceClipSpeaker(2, VoiceTestClips.BYSTANDER, VoiceSpeakerRole.CONTEXT, 500))))
            .thenReturn(Map.of("clip", List.of(targetTrack, movedTrack)));
        when(labels.findByClip("clip")).thenReturn(List.of(movedLabel));

        VoiceClipDetails details = service.details("clip");

        assertThat(details.clip()).isEqualTo(after);
        assertThat(details.speakers()).containsExactly(targetTrack, movedTrack);
        assertThat(details.labels()).containsExactly(movedLabel);
    }

    @Test
    void aMissingClipIsNotFound() {
        when(clips.lockForDeletion(List.of("clip"))).thenReturn(List.of());

        assertThatThrownBy(() -> service.delete(server, "mod@example.com", "clip", "cleanup"))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_NOT_FOUND);
    }

    private static VoiceClip.VoiceClipBuilder clip() {
        return VoiceClip.builder()
            .id("clip")
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .storageKey("modl_instance/voice/clip.modlvoice")
            .status(MediaStatus.COMPLETE)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW);
    }
}
