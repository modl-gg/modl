package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.storage.ObjectStorage;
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
import gg.modl.backend.voice.repository.VoiceArchiveSwap;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HeldClipMinimizerTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String SOURCE_KEY = "modl_instance/voice/clip.modlvoice";

    private static final VoiceClipSpeaker TARGET_TRACK = new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500);

    private final Server server = TestServers.server("server", "owner@example.com");
    private final byte[] archive = VoiceTestClips.twoSpeakers();
    private VoiceClipRepository clips;
    private ObjectStorage storage;
    private StorageDeletionService deletions;
    private HeldClipMinimizer minimizer;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        storage = mock(ObjectStorage.class);
        when(storage.read(SOURCE_KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
        StorageMetadataService metadata = mock(StorageMetadataService.class);
        when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.RECORDED);
        deletions = mock(StorageDeletionService.class);
        when(clips.swapArchive(any())).thenReturn(true);
        when(clips.lockById("clip")).thenReturn(Optional.of(clip().build()));
        when(clips.speakersOf(List.of("clip"))).thenReturn(Map.of("clip", List.of(TARGET_TRACK,
            new VoiceClipSpeaker(1, VoiceTestClips.REPORTER, VoiceSpeakerRole.REPORTER, 500))));
        VoiceClipRewriter rewriter = new VoiceClipRewriter(clips, storage, mock(StorageLimitPolicy.class), metadata, deletions,
            new ImmediateUnitOfWork(), List.of());
        minimizer = new HeldClipMinimizer(clips, rewriter, new MutableClock(NOW));
    }

    @Test
    void aHeldClipIsRewrittenToTheTargetTrackAndTheOldFileIsDeleted() {
        minimizer.minimize(server, List.of(clip().build()));

        ArgumentCaptor<VoiceArchiveSwap> swap = ArgumentCaptor.forClass(VoiceArchiveSwap.class);
        verify(clips).swapArchive(swap.capture());
        assertThat(swap.getValue().expectedStorageKey()).isEqualTo(SOURCE_KEY);
        assertThat(swap.getValue().minimizedAt()).isEqualTo(NOW);
        assertThat(swap.getValue().speakers()).containsExactly(TARGET_TRACK);
        verify(deletions).deleteWithUnit(server, List.of(SOURCE_KEY));
    }

    @Test
    void preservedAndMinimizedClipsAreNeverRead() {
        minimizer.minimize(server, List.of(clip().preservedAt(NOW).preservedBy("Owner").preservedReason("appeal").build(),
            clip().minimizedAt(NOW).build()));

        verifyNoInteractions(storage, deletions);
        verify(clips, never()).swapArchive(any());
    }

    @Test
    void aClipThatHoldsOnlyTracksOfItsTargetIsNeverRead() {
        when(clips.speakersOf(List.of("clip"))).thenReturn(Map.of("clip", List.of(TARGET_TRACK,
            new VoiceClipSpeaker(1, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500))));

        minimizer.minimize(server, List.of(clip().build()));

        verifyNoInteractions(storage, deletions);
    }

    @Test
    void theSpeakersOfAPageAreLoadedOnce() {
        List<VoiceClip> page = List.of(clip().id("first").build(), clip().id("second").build());

        minimizer.minimize(server, page);

        verify(clips).speakersOf(List.of("first", "second"));
        verify(clips, never()).speakers(any());
    }

    private VoiceClip.VoiceClipBuilder clip() {
        return VoiceClip.builder()
            .id("clip")
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .fileSize(archive.length)
            .durationMs(2_000)
            .trackCount(2)
            .storageKey(SOURCE_KEY)
            .status(MediaStatus.COMPLETE)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW);
    }
}
