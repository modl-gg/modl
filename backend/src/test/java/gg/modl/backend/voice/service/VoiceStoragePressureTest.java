package gg.modl.backend.voice.service;

import gg.modl.backend.ticket.service.TicketEvidenceService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureGrants;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.UploadLimits;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceStoragePressureTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String KEY = "modl_instance/voice/new.modlvoice";

    private final Server server = TestServers.server("server", "owner@example.com");
    private final MutableClock clock = new MutableClock(NOW);
    private StorageLimitPolicy limits;
    private UploadLimits uploadLimits;
    private VoiceClipRepository clips;
    private MediaDeletionService deletion;
    private OperatorNotice notice;
    private VoiceStoragePressure pressure;
    private boolean pruned;

    @BeforeEach
    void setUp() {
        limits = mock(StorageLimitPolicy.class);
        when(limits.uploadDeadline()).thenReturn(NOW.plusSeconds(900));
        uploadLimits = mock(UploadLimits.class);
        when(uploadLimits.maxStorageBytes()).thenReturn(10_000L);
        clips = mock(VoiceClipRepository.class);
        deletion = mock(MediaDeletionService.class);
        notice = mock(OperatorNotice.class);
        pressure = new VoiceStoragePressure(limits, uploadLimits, mock(ConfirmedStorageTotal.class), clips, deletion, notice, clock);
    }

    @Test
    void aFullLimitRemovesTheOldestUnheldClipsUntilTheUploadFits() {
        storageFullUntilPruned(700);
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE)))
            .thenReturn(List.of(clip("oldest", 400), clip("held", 400), clip("next", 400), clip("newest", 400)));
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("oldest", "held", "next", "newest"))).thenReturn(Set.of("held"));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("oldest", "next"))).thenAnswer(call -> freed(2L));

        pressure.reserve(server, KEY, 700);

        verify(deletion, times(1)).deleteUnheld(any(), any(), anyList());
        verify(deletion).deleteUnheld(server, MediaKind.VOICE, List.of("oldest", "next"));
        verify(limits, times(3)).reserve(eq(KEY), eq(700L), any());
        verify(notice).publish(anyString(), any(), any());
    }

    @Test
    void aShortageLargerThanTheUploadIsClearedCompletely() {
        storageFullUntilPruned(1_000);
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE)))
            .thenReturn(List.of(clip("a", 400), clip("b", 400), clip("c", 400), clip("d", 400)));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("a", "b", "c"))).thenAnswer(call -> freed(3L));

        pressure.reserve(server, KEY, 100);

        verify(deletion).deleteUnheld(server, MediaKind.VOICE, List.of("a", "b", "c"));
    }

    @Test
    void nothingIsRemovedWhenTheClipsCannotCoverTheShortage() {
        doThrow(StorageLimitExceededException.totalLimit("full", 1_000_000)).when(limits).reserve(anyString(), anyLong(), any());
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE))).thenReturn(List.of(clip("a", 400), clip("b", 400)));

        assertThatThrownBy(() -> pressure.reserve(server, KEY, 100)).isInstanceOf(StorageLimitExceededException.class);

        verify(deletion, never()).deleteUnheld(any(), any(), anyList());
        verifyNoInteractions(notice);
    }

    @Test
    void theNoticeRepeatsAtMostOncePerInterval() {
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE))).thenReturn(List.of(clip("a", 400)));
        when(deletion.heldAmong(any(), any(), anyList())).thenReturn(Set.of());
        when(deletion.deleteUnheld(any(), any(), anyList())).thenReturn(1L);

        pressure.prune(server, 100);
        clock.advance(Duration.ofMinutes(30));
        pressure.prune(server, 100);
        verify(notice, times(1)).publish(anyString(), any(), any());

        clock.advance(VoiceStoragePressure.NOTICE_INTERVAL);
        pressure.prune(server, 100);
        verify(notice, times(2)).publish(anyString(), any(), any());
    }

    @Test
    void nothingIsRemovedWhenOnlyHeldClipsRemain() {
        doThrow(StorageLimitExceededException.totalLimit("full", 100)).when(limits).reserve(anyString(), anyLong(), any());
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE))).thenReturn(List.of(clip("held", 400)));
        when(deletion.heldAmong(server, MediaKind.VOICE, List.of("held"))).thenReturn(Set.of("held"));

        assertThatThrownBy(() -> pressure.reserve(server, KEY, 100)).isInstanceOf(StorageLimitExceededException.class);

        verify(deletion, never()).deleteUnheld(any(), any(), anyList());
        verifyNoInteractions(notice);
    }

    @Test
    void aLowDiskRefusalRemovesNothing() {
        doThrow(new StorageLimitExceededException("low disk")).when(limits).reserve(anyString(), anyLong(), any());

        assertThatThrownBy(() -> pressure.reserve(server, KEY, 100)).isInstanceOf(StorageLimitExceededException.class);

        verifyNoInteractions(clips, deletion);
    }

    @Test
    void aMemberUploadWithoutAGrantRemovesNothingEvenWhenStorageIsFull() {
        doThrow(new StorageLimitExceededException("full")).when(limits).reserve(anyString(), anyLong(), any());
        when(limits.maxUploadBytes(MediaCategory.VOICE)).thenReturn(8L * 1024 * 1024);
        when(clips.findOldestComplete(any(), eq(VoiceStoragePressure.PAGE_SIZE))).thenReturn(List.of(clip("evidence", 8_000_000)));
        CaptureGrants grants = mock(CaptureGrants.class);
        when(grants.claim(any(), anyString(), anyString(), anyString())).thenReturn(Optional.empty());
        VoiceChatSettingsStore voiceChat = mock(VoiceChatSettingsStore.class);
        when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(evidenceOn(), 1L, NOW));
        VoiceClipService service = new VoiceClipService(clips, grants, voiceChat, mock(VoiceExemptionService.class), pressure, limits,
            mock(ObjectStorage.class), mock(TicketEvidenceService.class), new ImmediateUnitOfWork(), clock);
        MinecraftCredential member = MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby");

        assertThatThrownBy(() -> service.initUpload(server, member, new VoiceClipUpload(VoiceTestClips.TARGET, 8L * 1024 * 1024,
            2_000, 2, "1.21.11", "lobby", "made-up", VoiceClipReason.REPORT, VoicePluginName.SIMPLE_VOICE_CHAT, "2.6.27")))
            .isInstanceOf(ForbiddenException.class);

        verify(limits, never()).reserve(anyString(), anyLong(), any());
        verifyNoInteractions(deletion);
        verify(clips, never()).insert(any());
    }

    @Test
    void clipsThatAnotherCallerRemovedAreChosenAgain() {
        storageFullUntilPruned(400);
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE)))
            .thenReturn(List.of(clip("gone", 400)))
            .thenReturn(List.of(clip("next", 400)));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("gone"))).thenReturn(0L);
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("next"))).thenAnswer(call -> freed(1L));

        pressure.reserve(server, KEY, 400);

        verify(deletion).deleteUnheld(server, MediaKind.VOICE, List.of("next"));
        verify(notice, times(1)).publish(anyString(), any(), any());
    }

    @Test
    void spaceThatAnotherUploadTookIsFreedOnceMore() {
        FullStorage storage = new FullStorage(clip("a", 400), clip("b", 400), clip("c", 400));
        storage.afterNextRemoval(() -> storage.take(400));

        pressure.reserve(server, KEY, 400);

        assertThat(storage.remaining()).containsExactly("c");
    }

    @Test
    void theRefusalStandsWhenTheFreedSpaceIsTakenEveryTime() {
        when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE))).thenReturn(List.of(clip("a", 400)));
        when(deletion.deleteUnheld(server, MediaKind.VOICE, List.of("a"))).thenReturn(1L);
        doThrow(StorageLimitExceededException.totalLimit("full", 400)).when(limits).reserve(eq(KEY), anyLong(), any());

        assertThatThrownBy(() -> pressure.reserve(server, KEY, 400)).isInstanceOf(StorageLimitExceededException.class);

        verify(deletion, times(VoiceStoragePressure.MAX_PRUNE_ROUNDS)).deleteUnheld(any(), any(), anyList());
    }

    @Test
    void twoUploadsAtOnceBothFitAndRemoveNoMoreThanTheyNeed() throws Exception {
        FullStorage storage = new FullStorage(clip("a", 400), clip("b", 400), clip("c", 400));
        storage.refuseTogether(2);
        ExecutorService uploads = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = uploads.submit(() -> pressure.reserve(server, KEY, 400));
            Future<?> second = uploads.submit(() -> pressure.reserve(server, KEY, 400));

            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            uploads.shutdownNow();
        }

        assertThat(storage.remaining()).containsExactly("c");
    }

    private void storageFullUntilPruned(long shortageBytes) {
        doAnswer(call -> {
            if (!pruned) {
                throw StorageLimitExceededException.totalLimit("full", shortageBytes);
            }
            return null;
        }).when(limits).reserve(eq(KEY), anyLong(), any());
    }

    private long freed(long removed) {
        pruned = true;
        return removed;
    }

    private final class FullStorage {
        private final List<VoiceClip> stored;
        private final AtomicInteger refusals = new AtomicInteger();
        private long freeBytes;
        private @Nullable CyclicBarrier together;
        private Runnable afterRemoval = () -> {
        };

        FullStorage(VoiceClip... stored) {
            this.stored = new ArrayList<>(List.of(stored));
            when(clips.findOldestComplete(isNull(), eq(VoiceStoragePressure.PAGE_SIZE))).thenAnswer(call -> snapshot());
            when(deletion.deleteUnheld(any(), any(), anyList())).thenAnswer(call -> remove(call.getArgument(2)));
            doAnswer(call -> {
                admit(call.getArgument(1));
                return null;
            }).when(limits).reserve(eq(KEY), anyLong(), any());
        }

        void refuseTogether(int callers) {
            together = new CyclicBarrier(callers);
        }

        void afterNextRemoval(Runnable action) {
            afterRemoval = action;
        }

        synchronized void take(long bytes) {
            freeBytes -= bytes;
        }

        synchronized List<String> remaining() {
            return stored.stream().map(VoiceClip::id).toList();
        }

        private synchronized List<VoiceClip> snapshot() {
            return List.copyOf(stored);
        }

        private long remove(List<String> clipIds) {
            long removed = removeStored(clipIds);
            Runnable action = afterRemoval;
            afterRemoval = () -> {
            };
            action.run();
            return removed;
        }

        private synchronized long removeStored(List<String> clipIds) {
            List<VoiceClip> gone = stored.stream().filter(clip -> clipIds.contains(clip.id())).toList();
            stored.removeAll(gone);
            freeBytes += gone.stream().mapToLong(VoiceClip::fileSize).sum();
            return gone.size();
        }

        private void admit(long bytes) throws Exception {
            long shortage = takeOrMeasureShortage(bytes);
            if (shortage == 0) {
                return;
            }
            CyclicBarrier barrier = together;
            if (barrier != null && refusals.incrementAndGet() <= barrier.getParties()) {
                barrier.await(30, TimeUnit.SECONDS);
            }
            throw StorageLimitExceededException.totalLimit("full", shortage);
        }

        private synchronized long takeOrMeasureShortage(long bytes) {
            if (freeBytes >= bytes) {
                freeBytes -= bytes;
                return 0;
            }
            return bytes - freeBytes;
        }
    }

    private static VoiceChatSettings evidenceOn() {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        return new VoiceChatSettings(defaults.voiceMutes(), true, defaults.bufferEveryone(), defaults.windowSeconds(),
            defaults.contextSpeakers(), defaults.maxContextSpeakers(), defaults.memoryShareMb(), defaults.clipSeconds(), "", null, null);
    }

    private static VoiceClip clip(String id, long size) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid(VoiceTestClips.TARGET)
            .serverName("survival")
            .fileSize(size)
            .storageKey("modl_instance/voice/" + id + ".modlvoice")
            .status(MediaStatus.COMPLETE)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW.minusSeconds(3_600))
            .build();
    }
}
