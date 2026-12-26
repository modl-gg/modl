package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.storage.ObjectStorage;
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
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import gg.modl.backend.voice.service.VoiceDataService.VoiceDataPurge;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class VoiceDataServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String PLAYER = VoiceTestClips.REPORTER;

    private final Server server = TestServers.server("server", "owner@example.com");
    private VoiceClipRepository clips;
    private MediaDeletionService deletions;
    private VoiceClipRewriter rewriter;
    private ObjectStorage storage;
    private PanelActionAuditor auditor;
    private LiveVoiceRecords liveRecords;
    private VoiceDataService service;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        deletions = mock(MediaDeletionService.class);
        rewriter = mock(VoiceClipRewriter.class);
        storage = mock(ObjectStorage.class);
        auditor = mock(PanelActionAuditor.class);
        liveRecords = mock(LiveVoiceRecords.class);
        when(liveRecords.export(PLAYER)).thenReturn(LiveVoiceRecords.Exported.NOTHING);
        when(liveRecords.purge(PLAYER)).thenReturn(LiveVoiceRecords.Purged.NOTHING);
        service = new VoiceDataService(clips, new VoiceDataExports(), deletions, rewriter, storage, auditor, JsonMapper.builder().build(),
            clipIds -> Map.of(), liveRecords, new ImmediateUnitOfWork(), new MutableClock(NOW));
    }

    @Test
    void aPurgeDeletesOwnClipsRewritesOthersKeepsKeptOnesAndAuditsTheTally() {
        VoiceClip own = clip("own", PLAYER, null);
        VoiceClip kept = clip("kept", VoiceTestClips.TARGET, NOW);
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(own, kept, shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), eq(Marks.forgetting(PLAYER)))).thenReturn(Outcome.REWRITTEN);
        when(clips.lockForDeletion(List.of("own"))).thenReturn(List.of(own));
        when(deletions.delete(server, MediaKind.VOICE, List.of("own"))).thenReturn(1L);

        VoiceDataPurge purge = service.purge(server, "owner@example.com", PLAYER, "erasure request");

        assertThat(purge).isEqualTo(new VoiceDataPurge(1, 1, 1, 0));
        verify(rewriter, never()).rewrite(eq(server), eq(kept), any(), any());
        verify(auditor).recordModerationAction(server, "owner@example.com",
            "Purged the voice data of " + PLAYER + " (1 deleted, 1 rewritten, 1 kept, 0 failed, 0 voice log lines and 0 watch entries deleted): erasure request");
    }

    @Test
    void aClipThatWasKeptWhileThePurgeRanIsNotDeleted() {
        VoiceClip own = clip("own", PLAYER, null);
        involving(own);
        when(clips.lockForDeletion(List.of("own"))).thenReturn(List.of(clip("own", PLAYER, NOW)));

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure")).isEqualTo(new VoiceDataPurge(0, 0, 1, 0));
        verify(deletions, never()).delete(server, MediaKind.VOICE, List.of("own"));
    }

    @Test
    void aClipThatCannotBeRewrittenIsCountedAsFailed() {
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), eq(Marks.forgetting(PLAYER)))).thenReturn(Outcome.FAILED);

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure").failedClips()).isEqualTo(1);
    }

    @Test
    void aClipThatWasPreservedWhileItWasRewrittenIsCountedAsKept() {
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), eq(Marks.forgetting(PLAYER)))).thenReturn(Outcome.PRESERVED);

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure")).isEqualTo(new VoiceDataPurge(0, 0, 1, 0));
    }

    @Test
    void aRequestedClipThatWasPreservedMeanwhileKeepsItsRequester() {
        VoiceClip requested = clip("requested", VoiceTestClips.TARGET, null).toBuilder().requesterId(PLAYER).build();
        involving(requested);
        when(clips.speakersOf(List.of("requested"))).thenReturn(Map.of("requested", List.of(
            new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500))));
        when(clips.lockById("requested")).thenReturn(Optional.of(clip("requested", VoiceTestClips.TARGET, NOW)));

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure")).isEqualTo(new VoiceDataPurge(0, 0, 1, 0));
        verify(clips, never()).forgetRequester(any(), any());
    }

    @Test
    void aPurgeThatStopsHalfwayIsStillAudited() {
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), eq(Marks.forgetting(PLAYER)))).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> service.purge(server, "owner@example.com", PLAYER, "erasure"))
            .isInstanceOf(IllegalStateException.class);

        ArgumentCaptor<String> description = ArgumentCaptor.forClass(String.class);
        verify(auditor).recordModerationAction(eq(server), eq("owner@example.com"), description.capture());
        assertThat(description.getValue()).startsWith("Partly purged the voice data of " + PLAYER);
    }

    @Test
    void aClipThePlayerOnlyRequestedForgetsTheRequesterWithoutARewrite() {
        VoiceClip requested = clip("requested", VoiceTestClips.TARGET, null).toBuilder().requesterId(PLAYER).build();
        involving(requested);
        when(clips.speakersOf(List.of("requested"))).thenReturn(Map.of("requested", List.of(
            new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500))));
        when(clips.forgetRequester("requested", PLAYER)).thenReturn(true);

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure")).isEqualTo(new VoiceDataPurge(0, 1, 0, 0));
        verify(rewriter, never()).rewrite(any(), any(), any(), any());
    }

    @Test
    void anExportThatFailsDoesNotEndAsACompleteArchive() {
        involving();
        when(liveRecords.export(PLAYER)).thenThrow(new IllegalStateException("database unavailable"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertThatThrownBy(() -> service.writeArchive(PLAYER, out)).isInstanceOf(IllegalStateException.class);

        assertThat(out.toByteArray()).isEmpty();
    }

    @Test
    void theLiveVoiceRecordsOfThePlayerArePurgedAndExportedWithTheClips() throws IOException {
        involving();
        when(liveRecords.purge(PLAYER)).thenReturn(new LiveVoiceRecords.Purged(3, 1));
        when(liveRecords.export(PLAYER)).thenReturn(new LiveVoiceRecords.Exported(List.of(new LiveVoiceRecords.LogEntry("transcript",
            "survival", NOW.toString(), NOW.toString(), "hello", null)), List.of()));

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure")).isEqualTo(new VoiceDataPurge(0, 0, 0, 0));
        verify(auditor).recordModerationAction(eq(server), eq("owner@example.com"),
            contains("3 voice log lines and 1 watch entries deleted"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.writeArchive(PLAYER, out);

        assertThat(entries(out.toByteArray())).containsExactly(VoiceDataService.LIVE_FILE, VoiceDataService.INDEX_FILE);
    }

    @Test
    void theExportGrantCarriesNoClipDetails() {
        VoiceDataService.VoiceDataExport export = service.export(server, "owner@example.com", PLAYER, "access request");

        assertThat(export.playerUuid()).isEqualTo(PLAYER);
        assertThat(service.exportedPlayer(export.token())).contains(PLAYER);
        verify(clips, never()).findIdsInvolving(any(), any(), anyInt());
    }

    @Test
    void theExportIndexMarksTheClipsThePlayerRequested() throws IOException {
        VoiceClip requested = clip("requested", VoiceTestClips.TARGET, null).toBuilder().requesterId(PLAYER).build();
        involving(requested);
        when(clips.speakersOf(List.of("requested"))).thenReturn(Map.of());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.writeArchive(PLAYER, out);

        assertThat(indexOf(out.toByteArray())).contains("\"clipId\":\"requested\"").contains("\"requested\":true");
    }

    @Test
    void theExportHoldsOnlyThePlayersOwnTracksAndAnIndex() throws IOException {
        byte[] archive = VoiceTestClips.twoSpeakers();
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null).toBuilder().fileSize(archive.length).build();
        involving(shared);
        when(clips.speakersOf(List.of("shared"))).thenReturn(Map.of("shared", List.of(
            new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500),
            new VoiceClipSpeaker(1, PLAYER, VoiceSpeakerRole.REPORTER, 500))));
        when(storage.read(shared.storageKey())).thenAnswer(call -> new ByteArrayInputStream(archive));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.writeArchive(PLAYER, out);

        assertThat(entries(out.toByteArray())).containsExactly("shared/track-1.opus", VoiceDataService.INDEX_FILE);
        verify(auditor, never()).recordModerationAction(any(), any(), anyString());
    }

    private void involving(VoiceClip... page) {
        List<String> ids = Arrays.stream(page).map(VoiceClip::id).toList();
        when(clips.findIdsInvolving(PLAYER, null, VoiceDataService.PAGE_SIZE)).thenReturn(ids);
        when(clips.findByIds(ids)).thenReturn(List.of(page));
        Map<String, List<VoiceClipSpeaker>> speakers = new HashMap<>();
        for (VoiceClip clip : page) {
            speakers.put(clip.id(), List.of(new VoiceClipSpeaker(0, clip.targetUuid(), VoiceSpeakerRole.TARGET, 500),
                new VoiceClipSpeaker(1, PLAYER, VoiceSpeakerRole.REPORTER, 500)));
        }
        when(clips.speakersOf(ids)).thenReturn(speakers);
    }

    private static String indexOf(byte[] zip) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if (entry.getName().equals(VoiceDataService.INDEX_FILE)) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new IOException("the export has no index");
    }

    private static List<String> entries(byte[] zip) throws IOException {
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                names.add(entry.getName());
            }
        }
        return names;
    }

    private static VoiceClip clip(String id, String target, @Nullable Instant preservedAt) {
        return VoiceClip.builder()
            .id(id)
            .targetUuid(target)
            .serverName("survival")
            .durationMs(2_000)
            .trackCount(2)
            .storageKey("modl_instance/voice/" + id + ".modlvoice")
            .status(MediaStatus.COMPLETE)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .preservedAt(preservedAt)
            .preservedBy(preservedAt == null ? null : "Owner")
            .preservedReason(preservedAt == null ? null : "appeal")
            .createdAt(NOW)
            .build();
    }
}
