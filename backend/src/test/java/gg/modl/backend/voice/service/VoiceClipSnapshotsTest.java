package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceClipSnapshotsTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String QUIET = "quiet";
    private static final String REWRITTEN = "rewritten";

    private final Map<String, Integer> revisions = new HashMap<>();
    private final List<List<String>> loads = new ArrayList<>();
    private VoiceClipSnapshots snapshots;

    @BeforeEach
    void setUp() {
        VoiceClipRepository clips = mock(VoiceClipRepository.class);
        when(clips.findByIds(anyCollection())).thenAnswer(call -> found(call.getArgument(0)));
        when(clips.speakersOf(anyCollection())).thenAnswer(call -> found(call.getArgument(0)).stream()
            .collect(Collectors.toMap(VoiceClip::id, clip -> List.of(speaker(revisions.getOrDefault(clip.id(), 0))))));
        snapshots = new VoiceClipSnapshots(clips, new ImmediateUnitOfWork());
        revisions.put(QUIET, 0);
        revisions.put(REWRITTEN, 0);
    }

    @Test
    void onlyAClipRewrittenBetweenTheReadsIsReadAgain() {
        VoiceClipSnapshots.Page<Integer> page = snapshots.read(List.of(QUIET, REWRITTEN),
            ids -> loadThen(ids, () -> rewriteOnLoad(1)));

        assertThat(page.changing()).isEmpty();
        assertThat(loads).containsExactly(List.of(QUIET, REWRITTEN), List.of(REWRITTEN));
        assertThat(page.settled()).allSatisfy(snapshot -> {
            int revision = snapshot.attachment();
            assertThat(snapshot.clip().revision()).isEqualTo(revisionId(revision));
            assertThat(snapshot.speakers()).containsExactly(speaker(revision));
        });
        assertThat(page.settled()).extracting(snapshot -> snapshot.clip().id()).containsExactlyInAnyOrder(QUIET, REWRITTEN);
    }

    @Test
    void aClipThatKeepsChangingIsNeverHandedOut() {
        VoiceClipSnapshots.Attachments<Integer> changing = ids -> loadThen(ids, () -> rewriteOnLoad(Integer.MAX_VALUE));

        VoiceClipSnapshots.Page<Integer> page = snapshots.read(List.of(REWRITTEN), changing);

        assertThat(page.settled()).isEmpty();
        assertThat(page.changing()).extracting(VoiceClip::id).containsExactly(REWRITTEN);
        assertThat(loads).hasSize(VoiceClipSnapshots.MAX_READS);
        assertThatThrownBy(() -> snapshots.find(REWRITTEN, changing))
            .hasFieldOrPropertyWithValue("machineCode", VoiceFailures.VOICE_CLIP_CHANGED);
    }

    @Test
    void aClipDeletedBetweenTheReadsIsGone() {
        assertThat(snapshots.find(REWRITTEN, ids -> loadThen(ids, () -> revisions.remove(REWRITTEN)))).isEmpty();
        assertThat(snapshots.find("missing", ids -> loadThen(ids, () -> { }))).isEmpty();
    }

    private Map<String, Integer> loadThen(List<String> ids, Runnable meanwhile) {
        loads.add(ids);
        Map<String, Integer> loaded = ids.stream().collect(Collectors.toMap(Function.identity(), id -> revisions.getOrDefault(id, 0)));
        meanwhile.run();
        return loaded;
    }

    private void rewriteOnLoad(int lastLoad) {
        if (loads.size() <= lastLoad) {
            revisions.merge(REWRITTEN, 1, Integer::sum);
        }
    }

    private List<VoiceClip> found(Collection<String> ids) {
        return ids.stream().filter(revisions::containsKey).map(id -> VoiceClip.builder().id(id).targetUuid(VoiceTestClips.TARGET)
            .status(MediaStatus.COMPLETE).sha256(revisionId(revisions.getOrDefault(id, 0))).createdAt(NOW).build()).toList();
    }

    private static String revisionId(int revision) {
        return "revision-" + revision;
    }

    private static VoiceClipSpeaker speaker(int trackIndex) {
        return new VoiceClipSpeaker(trackIndex, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 500);
    }
}
