package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.media.retention.MediaRetentionSweep;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadConfirmation;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VoiceRetentionTaskTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final byte[] ARCHIVE = VoiceTestClips.twoSpeakers();
    private static final List<VoiceClipSpeaker> TWO_SPEAKERS = List.of(
        new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500),
        new VoiceClipSpeaker(1, VoiceTestClips.REPORTER, VoiceSpeakerRole.REPORTER, 500));

    private static final Instant UNUSABLE_CUTOFF = NOW.minus(MediaRetentionSweep.UNUSABLE_AGE);
    private static final Instant EXPIRY_CUTOFF = NOW.minus(Duration.ofDays(30));

    private final Server server = TestServers.server("server", "owner@example.com");
    private final VoiceClipRepository clips = mock(VoiceClipRepository.class);
    private final MediaDeletionService deletion = mock(MediaDeletionService.class);
    private final HeldClipMinimizer minimizer = mock(HeldClipMinimizer.class);

    @Test
    void clipsThatNeverBecameUsableAreDeletedAfterADayWhateverHoldsThem() {
        when(clips.findUnusable(eq(UNUSABLE_CUTOFF), isNull(), anyInt()))
            .thenReturn(List.of(clip("failed", MediaStatus.FAILED), clip("pending", MediaStatus.PENDING)));
        when(deletion.delete(server, MediaKind.VOICE, List.of("failed", "pending"))).thenReturn(2L);

        assertThat(task(minimizer).purge(server, NOW)).isEqualTo(2L);

        verify(deletion, never()).deleteUnheld(server, MediaKind.VOICE, List.of("failed", "pending"));
    }

    @Test
    void theHeldClipsOfAPageAreHandedToTheMinimizerTogether() {
        VoiceClip first = clip("first", MediaStatus.COMPLETE);
        VoiceClip free = clip("free", MediaStatus.COMPLETE);
        VoiceClip second = clip("second", MediaStatus.COMPLETE);
        expired(first, free, second);
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("first", "free", "second"))).thenReturn(Set.of("first", "second"));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("first", "free", "second"))).thenReturn(1L);

        assertThat(task(minimizer).purge(server, NOW)).isEqualTo(1L);

        verify(minimizer).minimize(server, List.of(first, second));
    }

    @Test
    void clipsAfterOneThatCannotBeRewrittenAreStillHandled() {
        VoiceClip broken = clip("broken", MediaStatus.COMPLETE);
        VoiceClip fine = clip("fine", MediaStatus.COMPLETE);
        VoiceClip free = clip("free", MediaStatus.COMPLETE);
        expired(broken, fine, free);
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("broken", "fine", "free"))).thenReturn(Set.of("broken", "fine"));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("broken", "fine", "free"))).thenReturn(1L);
        when(clips.speakersOf(List.of("broken", "fine"))).thenReturn(Map.of("broken", TWO_SPEAKERS, "fine", TWO_SPEAKERS));
        when(clips.lockById("broken")).thenThrow(new IllegalStateException("constraint"));
        when(clips.lockById("fine")).thenReturn(Optional.of(fine));
        when(clips.swapArchive(any())).thenReturn(true);
        StorageMetadataService metadata = mock(StorageMetadataService.class);
        when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.RECORDED);

        assertThat(task(realMinimizer(serving(ARCHIVE), mock(StorageLimitPolicy.class), metadata)).purge(server, NOW)).isEqualTo(1L);

        verify(clips).swapArchive(argThat(swap -> swap.clipId().equals("fine")));
    }

    @Test
    void aFullStorageDoesNotStopRetention() {
        VoiceClip held = clip("held", MediaStatus.COMPLETE);
        VoiceClip free = clip("free", MediaStatus.COMPLETE);
        expired(held, free);
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("held", "free"))).thenReturn(Set.of("held"));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("held", "free"))).thenReturn(1L);
        when(clips.speakersOf(List.of("held"))).thenReturn(Map.of("held", TWO_SPEAKERS));
        StorageLimitPolicy limits = mock(StorageLimitPolicy.class);
        doThrow(new StorageLimitExceededException("low disk space")).when(limits).reserveRewrite(anyString(), anyLong(), anyLong(), any());

        assertThat(task(realMinimizer(serving(ARCHIVE), limits, mock(StorageMetadataService.class))).purge(server, NOW)).isEqualTo(1L);

        verify(clips, never()).swapArchive(any());
    }

    @Test
    void aReducedClipIsNeverReadAgainAndIsDeletedOnceNothingHoldsIt() {
        ObjectStorage storage = mock(ObjectStorage.class);
        expired(clip("reduced", MediaStatus.COMPLETE).toBuilder().trackCount(1).minimizedAt(NOW.minusSeconds(3_600)).build());
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("reduced"))).thenReturn(Set.of("reduced"));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("reduced"))).thenReturn(0L, 1L);
        VoiceRetentionTask task = task(realMinimizer(storage, mock(StorageLimitPolicy.class), mock(StorageMetadataService.class)));

        assertThat(task.purge(server, NOW)).isZero();
        assertThat(task.purge(server, NOW)).isEqualTo(1L);

        verify(storage, never()).read(anyString());
    }

    private void expired(VoiceClip... page) {
        when(clips.findCompletedBefore(eq(EXPIRY_CUTOFF), isNull(), anyInt())).thenReturn(List.of(page));
    }

    private static ObjectStorage serving(byte[] archive) {
        ObjectStorage storage = mock(ObjectStorage.class);
        when(storage.read(anyString())).thenAnswer(call -> new ByteArrayInputStream(archive));
        return storage;
    }

    private HeldClipMinimizer realMinimizer(ObjectStorage storage, StorageLimitPolicy limits, StorageMetadataService metadata) {
        return new HeldClipMinimizer(clips, new VoiceClipRewriter(clips, storage, limits, metadata, mock(StorageDeletionService.class),
            new ImmediateUnitOfWork(), List.of()), new MutableClock(NOW));
    }

    private VoiceRetentionTask task(HeldClipMinimizer usedMinimizer) {
        DataRetentionSettingsService settings = mock(DataRetentionSettingsService.class);
        when(settings.getDataRetentionSettings(any())).thenReturn(DataRetentionSettings.builder().voiceClipDays(30).build());
        TimedDrain drain = new TimedDrain(500, 1_000, Duration.ofMinutes(2), () -> 0L, () -> true);
        return new VoiceRetentionTask(settings, clips, new MediaRetentionSweep(deletion, drain), usedMinimizer);
    }

    private static VoiceClip clip(String id, MediaStatus status) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .fileSize(ARCHIVE.length)
            .trackCount(2)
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
