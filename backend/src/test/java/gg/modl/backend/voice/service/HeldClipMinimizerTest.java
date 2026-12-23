package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaStatus;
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
import gg.modl.backend.voice.data.VoiceRequesterKind;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HeldClipMinimizerTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String SOURCE_KEY = "modl_instance/voice-clips/clip.modlvoice";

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
        when(clips.speakers("clip")).thenReturn(List.of(new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500),
            new VoiceClipSpeaker(1, VoiceTestClips.REPORTER, VoiceSpeakerRole.REPORTER, 400)));
        when(clips.swapToMinimized(eq("clip"), eq(SOURCE_KEY), anyString(), anyLong(), anyString(), anyInt(), any(), any()))
            .thenReturn(true);
        minimizer = new HeldClipMinimizer(clips, storage, mock(StorageLimitPolicy.class), metadata, deletions,
            new ImmediateUnitOfWork(), new MutableClock(NOW));
    }

    @Test
    void aHeldClipIsRewrittenToTheTargetTrackAndTheOldFileIsDeleted() {
        assertThat(minimizer.minimize(server, clip().build())).isTrue();

        verify(clips).swapToMinimized(eq("clip"), eq(SOURCE_KEY), anyString(), anyLong(), anyString(), anyInt(),
            eq(new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500)), eq(NOW));
        verify(deletions).delete(server, List.of(SOURCE_KEY));
    }

    @Test
    void aPreservedClipIsNeverMinimized() {
        assertThat(minimizer.minimize(server, clip().preservedAt(NOW).preservedBy("Owner").preservedReason("appeal").build()))
            .isFalse();

        verifyNoInteractions(storage, deletions);
        verify(clips, never()).swapToMinimized(any(), any(), any(), anyLong(), any(), anyInt(), any(), any());
    }

    @Test
    void anAlreadyMinimizedClipIsLeftAlone() {
        assertThat(minimizer.minimize(server, clip().minimizedAt(NOW).build())).isFalse();

        verifyNoInteractions(storage);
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
            .requesterKind(VoiceRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW);
    }
}
