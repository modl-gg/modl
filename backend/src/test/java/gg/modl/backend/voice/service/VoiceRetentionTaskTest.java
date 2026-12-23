package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VoiceRetentionTaskTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final Server server = TestServers.server("server", "owner@example.com");
    private final VoiceClipRepository clips = mock(VoiceClipRepository.class);
    private final MediaDeletionService deletion = mock(MediaDeletionService.class);
    private final HeldClipMinimizer minimizer = mock(HeldClipMinimizer.class);

    @Test
    void anExpiredFailedClipIsDeletedEvenWhenAHoldNamesIt() {
        VoiceClip failed = clip("failed", MediaStatus.FAILED);
        VoiceClip held = clip("held", MediaStatus.COMPLETE);
        VoiceClip free = clip("free", MediaStatus.COMPLETE);
        when(clips.findSettledBefore(any(), isNull(), eq(VoiceRetentionTask.PAGE_SIZE))).thenReturn(List.of(failed, held, free));
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("held", "free"))).thenReturn(Set.of("held"));
        when(deletion.delete(server, MediaKind.VOICE, List.of("failed"))).thenReturn(1L);
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("free"))).thenReturn(1L);

        assertThat(task().purge(server, NOW)).isEqualTo(2L);

        verify(deletion).delete(server, MediaKind.VOICE, List.of("failed"));
        verify(minimizer).minimize(server, held);
        verify(minimizer, never()).minimize(server, failed);
    }

    private VoiceRetentionTask task() {
        DataRetentionSettingsService settings = mock(DataRetentionSettingsService.class);
        when(settings.getDataRetentionSettings(any())).thenReturn(DataRetentionSettings.builder().voiceClipDays(30).build());
        when(clips.findAbandonedUploads(any(), any(), eq(VoiceRetentionTask.PAGE_SIZE))).thenReturn(List.of());
        return new VoiceRetentionTask(settings, clips, deletion, minimizer);
    }

    private static VoiceClip clip(String id, MediaStatus status) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .storageKey("modl_instance/voice/" + id + ".modlvoice")
            .status(status)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW.minusSeconds(86_400L * 40))
            .build();
    }
}
