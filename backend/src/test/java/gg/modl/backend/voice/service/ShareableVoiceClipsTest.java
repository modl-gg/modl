package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.PublicMediaFiles;
import gg.modl.backend.media.share.ShareableMedia.PublicFile;
import gg.modl.backend.media.share.ShareableMedia.PublicFileState;
import gg.modl.backend.media.share.ShareableMedia.ShareSubject;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadConfirmation;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.voice.format.ScannedVoiceClip;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ShareableVoiceClipsTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String SOURCE_KEY = "modl_instance/voice/clip.modlvoice";
    private static final String SHARED_KEY = "modl_instance/voice/shared.modlvoice";

    private final Server server = TestServers.server("server", "owner@example.com");
    private final byte[] archive = VoiceTestClips.threeSpeakers();
    private VoiceClipRepository clips;
    private ObjectStorage storage;
    private StorageLimitPolicy limits;
    private StorageMetadataService metadata;
    private StorageDeletionService deletions;
    private ShareableVoiceClips shareable;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        storage = mock(ObjectStorage.class);
        when(storage.read(SOURCE_KEY)).thenAnswer(call -> new ByteArrayInputStream(archive));
        limits = mock(StorageLimitPolicy.class);
        metadata = mock(StorageMetadataService.class);
        when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.RECORDED);
        deletions = mock(StorageDeletionService.class);
        shareable = new ShareableVoiceClips(clips, mock(VoicePlayerNames.class), storage,
            new PublicMediaFiles(storage, limits, metadata, deletions), mock(PublicUrls.class));
    }

    @Test
    void aVoiceLinkMustExpire() {
        assertThat(shareable.expiries()).doesNotContain(MediaShareExpiry.NEVER).contains(MediaShareExpiry.THIRTY_DAYS);
    }

    @Test
    void theFirstShareWritesAnArchiveOfTheReportedPlayerOnly() throws Exception {
        stored(null);

        PublicFile file = shareable.preparePublicFile(server, subject());

        assertThat(file.written()).isTrue();
        verifyNoInteractions(metadata);
        ArgumentCaptor<InputStream> written = ArgumentCaptor.forClass(InputStream.class);
        verify(storage).write(eq(file.storageKey()), written.capture(), anyLong(), eq(VoiceClipService.CONTENT_TYPE));
        ScannedVoiceClip scanned = VoiceArchives.scan(written.getValue().readAllBytes());
        assertThat(scanned.manifest().getTracksList()).singleElement()
            .satisfies(track -> assertThat(track.getSpeakerUuid()).isEqualTo(VoiceTestClips.TARGET));
    }

    @Test
    void anExistingShareFileIsReused() {
        stored(SHARED_KEY);
        when(storage.stat(SHARED_KEY)).thenReturn(Optional.of(new StoredObject(SHARED_KEY, 10, VoiceClipService.CONTENT_TYPE, NOW)));

        assertThat(shareable.preparePublicFile(server, subject())).isEqualTo(PublicFile.existing(SHARED_KEY));
        verify(storage, never()).write(anyString(), any(InputStream.class), anyLong(), anyString());
    }

    @Test
    void aFailedWriteReleasesTheReservation() {
        stored(null);
        doThrow(new IllegalStateException("bucket unavailable")).when(storage).write(anyString(), any(InputStream.class), anyLong(), anyString());

        assertThatThrownBy(() -> shareable.preparePublicFile(server, subject())).isInstanceOf(IllegalStateException.class);

        verify(limits).cancel(anyString());
    }

    @Test
    void aWrittenFileIsAdoptedAndRecordedOnlyWhileNoneIsRecorded() {
        when(clips.setShareStorageKey("clip", null, SHARED_KEY)).thenReturn(true, false);

        assertThat(adopt(PublicFile.written(SHARED_KEY, 10, null))).isEqualTo(PublicFileState.IN_PLACE);
        assertThat(adopt(PublicFile.written(SHARED_KEY, 10, null))).isEqualTo(PublicFileState.SUPERSEDED);
        verify(metadata, times(1)).confirmUpload(server, SHARED_KEY, 10, VoiceClipService.CONTENT_TYPE);
    }

    @Test
    void aFileWhoseReservationLapsedIsNotAdopted() {
        when(clips.setShareStorageKey("clip", null, SHARED_KEY)).thenReturn(true);
        when(metadata.confirmUpload(any(), anyString(), anyLong(), anyString())).thenReturn(UploadConfirmation.EXPIRED);

        assertThatThrownBy(() -> adopt(PublicFile.written(SHARED_KEY, 10, null))).isInstanceOf(BaseApplicationException.class)
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_UPLOAD_EXPIRED);
    }

    @Test
    void aRecordedFileThatIsGoneFromStorageIsReplaced() {
        stored(SHARED_KEY);
        when(storage.stat(SHARED_KEY)).thenReturn(Optional.empty());

        PublicFile file = shareable.preparePublicFile(server, subject());

        assertThat(file.written()).isTrue();
        assertThat(file.replacedKey()).isEqualTo(SHARED_KEY);
        when(clips.setShareStorageKey("clip", SHARED_KEY, file.storageKey())).thenReturn(true);
        assertThat(adopt(file)).isEqualTo(PublicFileState.IN_PLACE);
        verify(deletions).deleteWithUnit(server, List.of(SHARED_KEY));
    }

    @Test
    void aReusedFileThatWasReleasedMeanwhileIsMissing() {
        stored(null);

        assertThat(adopt(PublicFile.existing(SHARED_KEY))).isEqualTo(PublicFileState.MISSING);
    }

    @Test
    void releasingHandsBackTheRecordedFile() {
        when(clips.clearShareStorageKey("clip")).thenReturn(Optional.of(SHARED_KEY));

        assertThat(shareable.releasePublicFile("clip")).contains(SHARED_KEY);
    }

    private PublicFileState adopt(PublicFile file) {
        return new ImmediateUnitOfWork().write(() -> shareable.adoptPublicFile(server, "clip", file));
    }

    private ShareSubject subject() {
        return new ShareSubject("clip", "the voice clip of Target");
    }

    private void stored(@Nullable String shareKey) {
        when(clips.findById("clip")).thenReturn(Optional.of(VoiceClip.builder()
            .id("clip")
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .fileSize(archive.length)
            .durationMs(2_000)
            .trackCount(3)
            .storageKey(SOURCE_KEY)
            .shareStorageKey(shareKey)
            .status(MediaStatus.COMPLETE)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW)
            .build()));
    }
}
