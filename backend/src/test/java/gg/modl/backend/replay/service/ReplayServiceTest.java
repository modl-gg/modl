package gg.modl.backend.replay.service;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.replay.data.ReplayLabelLimits;
import gg.modl.backend.replay.dto.InitReplayUploadResponse;
import gg.modl.backend.replay.dto.PanelReplayView;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReplayServiceTest {
    private static final Instant NOW = Instant.parse("2026-05-18T11:00:00Z");
    private static final String ACTOR = "mod@example.com";
    private static final long MAX_REPLAY_BYTES = 10L * 1024 * 1024;
    private static final String TARGET_UUID = "3f8c9c5a-6b6e-4f2c-9b7f-1a2b3c4d5e6f";
    private static final String UPLOAD_URL = "/v1/storage/objects/" + StorageNamespace.KEY_PREFIX + "replays/x.modlreplay?sig=1";

    @Mock
    private ReplayRepository replayRepository;

    @Mock
    private ObjectStorage objectStorage;

    @Mock
    private StorageLimitPolicy storageLimitPolicy;

    @Mock
    private PanelActionAuditor auditor;

    private static final Instant UPLOAD_DEADLINE = Instant.parse("2026-05-18T12:00:00Z");

    private final Server server = TestServers.server("server", "admin@example.com");
    private ReplayService replayService;

    @BeforeEach
    void setUp() {
        replayService = new ReplayService(replayRepository, objectStorage, storageLimitPolicy, auditor, new ImmediateUnitOfWork(),
            new MutableClock(NOW));
        lenient().when(storageLimitPolicy.maxUploadBytes(MediaCategory.REPLAY)).thenReturn(MAX_REPLAY_BYTES);
        lenient().when(storageLimitPolicy.uploadDeadline()).thenReturn(UPLOAD_DEADLINE);
    }

    @Test
    void initUploadRejectsReplaysWhenStorageIsFull() {
        doThrow(new StorageLimitExceededException("full")).when(storageLimitPolicy)
            .reserve(anyString(), eq(1024L), eq(UPLOAD_DEADLINE));

        assertThrows(StorageLimitExceededException.class, () -> replayService.initUpload(server, "1.21.4", 1024L, null, null));
        verifyNoInteractions(replayRepository, objectStorage);
    }

    @Test
    void initUploadRejectsFilesThatExceedTheReplayLimit() {
        ValidationException exception = assertThrows(
            ValidationException.class,
            () -> replayService.initUpload(server, "1.21.4", MAX_REPLAY_BYTES + 1, null, null)
        );

        assertEquals("Replay size must be between 1 byte and 10 MB", exception.getMessage());
        verifyNoInteractions(objectStorage, replayRepository);
    }

    @Test
    void initUploadPersistsTargetMetadataAndReturnsTheUploadTarget() {
        when(objectStorage.presignUpload(anyString(), eq("application/octet-stream"), eq(2048L)))
            .thenReturn(new UploadTarget(UPLOAD_URL, "PUT",
                Map.of("Content-Type", "application/octet-stream"), Instant.parse("2026-05-18T12:00:00Z")));

        InitReplayUploadResponse response = replayService.initUpload(server, "1.21.4", 2048L, " " + TARGET_UUID + " ", " TargetName ");

        ArgumentCaptor<ReplayDocument> replayCaptor = ArgumentCaptor.forClass(ReplayDocument.class);
        verify(replayRepository).insert(replayCaptor.capture());
        ReplayDocument saved = replayCaptor.getValue();
        verify(storageLimitPolicy).reserve(saved.getStorageKey(), 2048L, Instant.parse("2026-05-18T12:00:00Z"));
        assertEquals(TARGET_UUID, saved.getTargetUuid());
        assertEquals("TargetName", saved.getTargetName());
        assertEquals(MediaStatus.PENDING, saved.getStatus());
        assertEquals(NOW, saved.getCreatedAt());
        assertTrue(saved.getStorageKey().contains("/replays/"));
        assertEquals(UPLOAD_URL, response.uploadUrl());
    }

    @Test
    void anUploadThatCannotBeRecordedReleasesItsReservation() {
        when(objectStorage.presignUpload(anyString(), anyString(), eq(2048L)))
            .thenReturn(new UploadTarget(UPLOAD_URL, "PUT", Map.of(), UPLOAD_DEADLINE));
        IllegalStateException failure = new IllegalStateException("insert failed");
        doThrow(failure).when(replayRepository).insert(any());

        assertSame(failure, assertThrows(IllegalStateException.class,
            () -> replayService.initUpload(server, "1.21.4", 2048L, TARGET_UUID, "Target")));

        ArgumentCaptor<String> reserved = ArgumentCaptor.forClass(String.class);
        verify(storageLimitPolicy).reserve(reserved.capture(), eq(2048L), eq(UPLOAD_DEADLINE));
        verify(storageLimitPolicy).cancel(reserved.getValue());
    }

    @Test
    void anUploadThatCannotBePresignedReleasesItsReservation() {
        when(objectStorage.presignUpload(anyString(), anyString(), eq(2048L))).thenThrow(new IllegalStateException("no bucket"));

        assertThrows(IllegalStateException.class, () -> replayService.initUpload(server, "1.21.4", 2048L, TARGET_UUID, "Target"));

        verify(storageLimitPolicy).cancel(anyString());
        verifyNoInteractions(replayRepository);
    }

    @Test
    void labelsAreSavedOnlyOnCompleteReplays() {
        when(replayRepository.findById("replay-1")).thenReturn(Optional.of(pendingReplay()));

        assertFalse(replayService.submitLabels(server, ACTOR, "replay-1", labels(1)));
        verify(replayRepository, never()).saveLabels(anyString(), any());
        verifyNoInteractions(auditor);
    }

    @Test
    void everyLabelSubmissionIsSavedAndAuditedWithTheLabelledPlayer() {
        ReplayDocument replay = completeReplay();
        replay.setTargetName("Target");
        when(replayRepository.findById("replay-1")).thenReturn(Optional.of(replay));
        when(replayRepository.saveLabels(eq("replay-1"), any())).thenReturn(true);

        assertTrue(replayService.submitLabels(server, ACTOR, "replay-1", labels(ReplayLabelLimits.MAX_PLAYERS)));
        assertTrue(replayService.submitLabels(server, ACTOR, "replay-1", labels(1)));

        verify(replayRepository).saveLabels("replay-1", labels(ReplayLabelLimits.MAX_PLAYERS));
        verify(replayRepository).saveLabels("replay-1", labels(1));
        verify(auditor, times(2)).recordModerationAction(server, ACTOR, "Labelled the replay of Target");
    }

    @Test
    void labelsWhoseAuditEntryFailsAreNotReportedAsSaved() {
        when(replayRepository.findById("replay-1")).thenReturn(Optional.of(completeReplay()));
        when(replayRepository.saveLabels(eq("replay-1"), any())).thenReturn(true);
        doThrow(new IllegalStateException("audit down")).when(auditor)
            .recordModerationAction(server, ACTOR, "Labelled the replay of replay-1");

        assertThrows(IllegalStateException.class, () -> replayService.submitLabels(server, ACTOR, "replay-1", labels(1)));
    }

    @Test
    void labelsForAnOverlongReplayIdMatchNothing() {
        String overlong = "x".repeat(TextLimits.limit(REPLAYS.ID) + 1);

        assertFalse(replayService.submitLabels(server, ACTOR, overlong, labels(1)));
        verifyNoInteractions(replayRepository);
    }

    @Test
    void aPendingReplayIsViewableWithoutAFileUrl() {
        ReplayDocument pending = pendingReplay();
        pending.setCreatedAt(NOW);
        when(replayRepository.findById("replay-1")).thenReturn(Optional.of(pending));

        PanelReplayView view = replayService.getPanelReplay("replay-1").orElseThrow();

        assertEquals(MediaStatus.PENDING, view.status());
        assertEquals(List.of(), view.labels());
        assertNull(view.replayUrl());
    }

    @Test
    void aCompleteReplayIsViewableWithItsFileUrl() {
        ReplayDocument complete = completeReplay();
        complete.setCreatedAt(NOW);
        complete.setLabels(labels(1));
        when(replayRepository.findById("replay-1")).thenReturn(Optional.of(complete));

        PanelReplayView view = replayService.getPanelReplay("replay-1").orElseThrow();

        assertEquals(MediaStatus.COMPLETE, view.status());
        assertEquals(labels(1), view.labels());
        assertEquals(ReplayService.panelFileUrl("replay-1"), view.replayUrl());
    }

    @Test
    void aFailedReplayIsNotViewable() {
        ReplayDocument failed = pendingReplay();
        failed.setStatus(MediaStatus.FAILED);
        when(replayRepository.findById("replay-1")).thenReturn(Optional.of(failed));

        assertTrue(replayService.getPanelReplay("replay-1").isEmpty());
    }

    @Test
    void initUploadRejectsInvalidTargetUuid() {
        ValidationException exception = assertThrows(
            ValidationException.class,
            () -> replayService.initUpload(server, "1.21.4", 2048L, "not-a-uuid", "TargetName")
        );

        assertEquals("Target UUID must be a valid UUID", exception.getMessage());
        verifyNoInteractions(objectStorage, replayRepository);
    }

    @Test
    void initUploadRejectsLongTargetName() {
        ValidationException exception = assertThrows(
            ValidationException.class,
            () -> replayService.initUpload(server, "1.21.4", 2048L, TARGET_UUID, "x".repeat(17))
        );

        assertEquals("Target name is too long", exception.getMessage());
        verifyNoInteractions(objectStorage, replayRepository);
    }

    private static ReplayDocument completeReplay() {
        ReplayDocument replay = pendingReplay();
        replay.setStatus(MediaStatus.COMPLETE);
        return replay;
    }

    private static List<ReplayLabel> labels(int count) {
        return IntStream.range(0, count).mapToObj(index -> {
            ReplayLabel label = new ReplayLabel();
            label.setUuid("player-" + index);
            label.setVerdict("legit");
            label.setConfidence(80);
            return label;
        }).toList();
    }

    private static ReplayDocument pendingReplay() {
        ReplayDocument replay = new ReplayDocument();
        replay.setId("replay-1");
        replay.setStorageKey(StorageNamespace.KEY_PREFIX + "replays/replay-1.modlreplay");
        replay.setFileSize(2048L);
        replay.setStatus(MediaStatus.PENDING);
        return replay;
    }
}
