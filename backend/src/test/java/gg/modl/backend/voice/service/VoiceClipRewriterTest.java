package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.longThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.database.failure.DatabaseUnavailableException.Reason;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadConfirmation;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceClipRewriterTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String SOURCE_KEY = "modl_instance/voice/clip.modlvoice";

    private final Server server = TestServers.server("server", "owner@example.com");
    private final byte[] archive = VoiceTestClips.twoSpeakers();
    private VoiceClipRepository clips;
    private ObjectStorage storage;
    private StorageLimitPolicy limits;
    private StorageMetadataService metadata;
    private StorageDeletionService deletions;
    private VoiceClipRewriter rewriter;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        storage = mock(ObjectStorage.class);
        when(storage.read(SOURCE_KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
        limits = mock(StorageLimitPolicy.class);
        metadata = mock(StorageMetadataService.class);
        when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.RECORDED);
        deletions = mock(StorageDeletionService.class);
        when(clips.swapArchive(any())).thenReturn(true);
        when(clips.lockById("clip")).thenReturn(Optional.of(clip()));
        rewriter = new VoiceClipRewriter(clips, storage, limits, metadata, deletions, new ImmediateUnitOfWork(), List.of());
    }

    @Test
    void aRefusedReservationFailsTheRewriteWithoutWritingAnything() {
        doThrow(new StorageLimitExceededException("low disk space")).when(limits).reserveRewrite(anyString(), anyLong(), anyLong(), any());

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.FAILED);

        verify(storage, never()).write(anyString(), any(InputStream.class), anyLong(), anyString());
        verify(clips, never()).swapArchive(any());
    }

    @Test
    void theRewrittenFileIsReservedAsAReplacementOfTheClipsFile() {
        rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW));

        verify(limits).reserveRewrite(anyString(), longThat(bytes -> bytes < archive.length), eq((long) archive.length), any());
        verify(limits, never()).reserve(anyString(), anyLong(), any());
    }

    @Test
    void aFailedWriteCancelsTheReservationAndKeepsTheClip() {
        doThrow(new IllegalStateException("bucket unavailable")).when(storage)
            .write(anyString(), any(InputStream.class), anyLong(), anyString());

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.FAILED);

        verify(limits).cancel(anyString());
        verify(clips, never()).swapArchive(any());
        verify(deletions, never()).deleteWithUnit(any(), any());
    }

    @Test
    void aClipWhoseFileChangedMeanwhileKeepsItAndTheRewrittenOneIsDiscarded() {
        when(clips.lockById("clip")).thenReturn(Optional.of(clip().toBuilder().storageKey("modl_instance/voice/other.modlvoice").build()));

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.FAILED);

        assertOnlyTheRewrittenFileIsDiscarded();
        verify(clips, never()).swapArchive(any());
    }

    @Test
    void aClipThatWasDeletedMeanwhileFailsAndTheRewrittenFileIsDiscarded() {
        when(clips.lockById("clip")).thenReturn(Optional.empty());

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.FAILED);

        assertOnlyTheRewrittenFileIsDiscarded();
    }

    @Test
    void aClipThatWasPreservedMeanwhileStaysAsItIs() {
        when(clips.lockById("clip")).thenReturn(Optional.of(clip().toBuilder().preservedAt(NOW).preservedBy("Owner").build()));

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.PRESERVED);

        assertOnlyTheRewrittenFileIsDiscarded();
        verify(metadata, never()).confirmUpload(any(), anyString(), anyLong(), anyString());
        verify(clips, never()).swapArchive(any());
    }

    @Test
    void aClipThatWasMinimizedMeanwhileIsUnchanged() {
        when(clips.lockById("clip")).thenReturn(Optional.of(clip().toBuilder().minimizedAt(NOW).build()));

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.UNCHANGED);

        assertOnlyTheRewrittenFileIsDiscarded();
    }

    @Test
    void aFailedUnitDiscardsTheRewrittenFileAndFailsOnlyThisClip() {
        when(clips.swapArchive(any())).thenThrow(new IllegalStateException("constraint"));

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.FAILED);

        assertOnlyTheRewrittenFileIsDiscarded();
    }

    @Test
    void anUnavailableDatabaseEndsTheRunAndDiscardsTheRewrittenFile() {
        when(clips.lockById("clip")).thenThrow(new DatabaseUnavailableException(Reason.LOCK_LOST));

        assertThatThrownBy(() -> rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW)))
            .isInstanceOf(DatabaseUnavailableException.class);

        assertOnlyTheRewrittenFileIsDiscarded();
    }

    @Test
    void aBusyDatabaseEndsTheRunBeforeAnythingIsWritten() {
        doThrow(new DatabaseBusyException("busy", Duration.ofSeconds(1))).when(limits)
            .reserveRewrite(anyString(), anyLong(), anyLong(), any());

        assertThatThrownBy(() -> rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW)))
            .isInstanceOf(DatabaseBusyException.class);

        verify(storage, never()).write(anyString(), any(InputStream.class), anyLong(), anyString());
    }

    @Test
    void anUnconfirmedUploadIsDiscarded() {
        when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.EXPIRED);

        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.FAILED);

        verify(deletions).discard(eq(server), anyString());
        verify(clips, never()).swapArchive(any());
    }

    @Test
    void aSwappedClipDeletesItsOldFileInTheSameUnit() {
        assertThat(rewriter.rewrite(server, clip(), VoiceArchives::targetOnly, Marks.minimized(NOW))).isEqualTo(Outcome.REWRITTEN);

        verify(deletions).deleteWithUnit(server, List.of(SOURCE_KEY));
        verify(deletions, never()).discard(any(), anyString());
    }

    @Test
    void aRewriteThatChangesNothingLeavesTheClip() {
        assertThat(rewriter.rewrite(server, clip(), data -> Optional.empty(), Marks.minimized(NOW))).isEqualTo(Outcome.UNCHANGED);

        verify(limits, never()).reserveRewrite(anyString(), anyLong(), anyLong(), any());
    }

    private void assertOnlyTheRewrittenFileIsDiscarded() {
        verify(deletions).discard(eq(server), argThat(key -> !key.equals(SOURCE_KEY)));
        verify(deletions, never()).deleteWithUnit(any(), any());
    }

    private VoiceClip clip() {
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
            .createdAt(NOW)
            .build();
    }
}
