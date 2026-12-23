package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import gg.modl.backend.voice.service.VoiceDataService.VoiceDataPurge;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
    private VoiceDataService service;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipRepository.class);
        deletions = mock(MediaDeletionService.class);
        rewriter = mock(VoiceClipRewriter.class);
        storage = mock(ObjectStorage.class);
        auditor = mock(PanelActionAuditor.class);
        service = new VoiceDataService(clips, mock(VoiceClipStaffService.class), new VoiceDataExports(), deletions, rewriter, storage,
            auditor, JsonMapper.builder().build(), new MutableClock(NOW));
    }

    @Test
    void aPurgeDeletesOwnClipsRewritesOthersKeepsKeptOnesAndAuditsTheTally() {
        VoiceClip own = clip("own", PLAYER, null);
        VoiceClip kept = clip("kept", VoiceTestClips.TARGET, NOW);
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(own, kept, shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), isNull())).thenReturn(Outcome.REWRITTEN);
        when(deletions.delete(server, MediaKind.VOICE, List.of("own"))).thenReturn(1L);

        VoiceDataPurge purge = service.purge(server, "owner@example.com", PLAYER, "erasure request");

        assertThat(purge).isEqualTo(new VoiceDataPurge(1, 1, 1, 0));
        verify(rewriter, never()).rewrite(eq(server), eq(kept), any(), any());
        verify(auditor).recordModerationAction(server, "owner@example.com",
            "Purged the voice data of " + PLAYER + " (1 deleted, 1 rewritten, 1 kept, 0 failed): erasure request");
    }

    @Test
    void aClipThatCannotBeRewrittenIsCountedAsFailed() {
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), isNull())).thenReturn(Outcome.FAILED);

        assertThat(service.purge(server, "owner@example.com", PLAYER, "erasure").failedClips()).isEqualTo(1);
    }

    @Test
    void aPurgeThatStopsHalfwayIsStillAudited() {
        VoiceClip shared = clip("shared", VoiceTestClips.TARGET, null);
        involving(shared);
        when(rewriter.rewrite(eq(server), eq(shared), any(), isNull())).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> service.purge(server, "owner@example.com", PLAYER, "erasure"))
            .isInstanceOf(IllegalStateException.class);

        ArgumentCaptor<String> description = ArgumentCaptor.forClass(String.class);
        verify(auditor).recordModerationAction(eq(server), eq("owner@example.com"), description.capture());
        assertThat(description.getValue()).startsWith("Partly purged the voice data of " + PLAYER);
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
