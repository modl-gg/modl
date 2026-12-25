package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.doThrow;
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
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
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

    @Test
    void aHeldClipThatCannotBeReducedDoesNotStopRetention() {
        byte[] archive = VoiceTestClips.twoSpeakers();
        ObjectStorage storage = mock(ObjectStorage.class);
        when(storage.read(anyString())).thenAnswer(call -> new ByteArrayInputStream(archive));
        StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
        doThrow(new StorageLimitExceededException("low disk space")).when(limits).reserveRewrite(anyString(), anyLong(), anyLong(), any());
        HeldClipMinimizer realMinimizer = new HeldClipMinimizer(new VoiceClipRewriter(clips, storage, limits,
            mock(StorageMetadataService.class), mock(StorageDeletionService.class), new ImmediateUnitOfWork(), List.of()), new MutableClock(NOW));
        List<VoiceClip> held = IntStream.range(0, VoiceRetentionTask.PAGE_SIZE)
            .mapToObj(index -> clip("held-" + index, MediaStatus.COMPLETE).toBuilder().fileSize(archive.length).trackCount(2).build())
            .toList();
        VoiceClip later = clip("later", MediaStatus.COMPLETE);
        when(clips.findSettledBefore(any(), isNull(), eq(VoiceRetentionTask.PAGE_SIZE))).thenReturn(held);
        when(clips.findSettledBefore(any(), notNull(), eq(VoiceRetentionTask.PAGE_SIZE))).thenReturn(List.of(later));
        when(deletion.heldAmong(eq(server), eq(MediaKind.VOICE), anyList()))
            .thenAnswer(call -> {
                List<String> ids = call.getArgument(2);
                return ids.contains("later") ? Set.of() : Set.copyOf(ids);
            });
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("later"))).thenReturn(1L);

        assertThat(task(realMinimizer).purge(server, NOW)).isEqualTo(1L);

        verify(clips, never()).swapArchive(any());
    }

    @Test
    void aReducedClipIsNeverReadAgainAndIsDeletedOnceNothingHoldsIt() {
        ObjectStorage storage = mock(ObjectStorage.class);
        HeldClipMinimizer realMinimizer = new HeldClipMinimizer(new VoiceClipRewriter(clips, storage, mock(StorageLimitPolicy.class),
            mock(StorageMetadataService.class), mock(StorageDeletionService.class), new ImmediateUnitOfWork(), List.of()), new MutableClock(NOW));
        VoiceClip reduced = clip("reduced", MediaStatus.COMPLETE).toBuilder().trackCount(1).minimizedAt(NOW.minusSeconds(3_600)).build();
        when(clips.findSettledBefore(any(), isNull(), eq(VoiceRetentionTask.PAGE_SIZE))).thenReturn(List.of(reduced));
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("reduced"))).thenReturn(Set.of("reduced")).thenReturn(Set.of());
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("reduced"))).thenReturn(1L);
        VoiceRetentionTask task = task(realMinimizer);

        assertThat(task.purge(server, NOW)).isZero();
        assertThat(task.purge(server, NOW.plusSeconds(3_600))).isEqualTo(1L);

        verify(storage, never()).read(anyString());
    }

    private VoiceRetentionTask task() {
        return task(minimizer);
    }

    private VoiceRetentionTask task(HeldClipMinimizer usedMinimizer) {
        DataRetentionSettingsService settings = mock(DataRetentionSettingsService.class);
        when(settings.getDataRetentionSettings(any())).thenReturn(DataRetentionSettings.builder().voiceClipDays(30).build());
        when(clips.findAbandonedUploads(any(), any(), eq(VoiceRetentionTask.PAGE_SIZE))).thenReturn(List.of());
        return new VoiceRetentionTask(settings, clips, deletion, usedMinimizer);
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
