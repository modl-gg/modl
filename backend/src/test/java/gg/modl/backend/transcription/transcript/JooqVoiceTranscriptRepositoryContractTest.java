package gg.modl.backend.transcription.transcript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.settings.TranscriptionCredentialRules;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceLabelVerdict;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.repository.JooqVoiceClipLabelRepository;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class JooqVoiceTranscriptRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aTranscriptRoundTripsAndASecondSaveReplacesIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceTranscriptRepository transcripts = transcripts(database, "clip");
            VoiceTranscript first = transcript("clip", 0, "first words", null);
            database.unitOfWork().write(() -> transcripts.save(first));
            VoiceTranscript second = transcript("clip", 0, "second words", 0.2);
            database.unitOfWork().write(() -> transcripts.save(second));

            List<VoiceTranscript> found = transcripts.findByClip("clip");
            assertThat(found).hasSize(1);
            VoiceTranscript stored = found.getFirst();
            assertThat(stored.lines()).extracting(TranscriptLine::text).containsExactly("second words");
            assertThat(stored.lines().getFirst().noSpeechProbability()).isEqualTo(0.2);
            assertThat(stored.language()).isEqualTo("en");
            assertThat(stored.segmentTimestamps()).isTrue();
            assertThat(stored.modelTranscriber()).isFalse();
            assertThat(transcripts.findByClip("n".repeat(65))).isEmpty();
        }
    }

    @SqlContractTest
    void aModelNameAsLongAsTheModelRuleAllowsIsStored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceTranscriptRepository transcripts = transcripts(database, "clip");
            String model = "m".repeat(TranscriptionCredentialRules.MAX_MODEL_LENGTH);
            VoiceTranscript transcript = new VoiceTranscript("clip", 0, "speaches", model, "en", true, true, false, true,
                List.of(new TranscriptLine(0, 0, 1_500, "words", null, false, false)), NOW);
            database.unitOfWork().write(() -> transcripts.save(transcript));

            assertThat(transcripts.findByClip("clip").getFirst().model()).isEqualTo(model);
        }
    }

    @SqlContractTest
    void tracksAreDroppedAndRenumberedTogetherWithTheirLabels(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceTranscriptRepository transcripts = transcripts(database, "clip");
            JooqVoiceClipLabelRepository labels = new JooqVoiceClipLabelRepository(database.dsl(), database.upserts());
            database.unitOfWork().write(() -> {
                transcripts.save(transcript("clip", 0, "target", null));
                transcripts.save(transcript("clip", 1, "bystander", null));
                transcripts.save(transcript("clip", 2, "reporter", null));
                labels.save(new VoiceClipLabel("clip", 1, VoiceLabelVerdict.CLEAN, "", "staff", NOW));
                labels.save(new VoiceClipLabel("clip", 2, VoiceLabelVerdict.ABUSIVE, "shouting", "staff", NOW));
            });

            database.unitOfWork().write(() -> {
                transcripts.deleteTracks("clip", List.of(1));
                transcripts.moveTrack("clip", 2, 1);
                labels.deleteTracks("clip", List.of(1));
                labels.moveTrack("clip", 2, 1);
            });

            assertThat(transcripts.findByClips(List.of("clip")).get("clip"))
                .extracting(VoiceTranscript::trackIndex).containsExactly(0, 1);
            assertThat(transcripts.findByClip("clip").get(1).lines().getFirst().text()).isEqualTo("reporter");
            assertThat(labels.findByClip("clip")).extracting(VoiceClipLabel::trackIndex, VoiceClipLabel::verdict)
                .containsExactly(tuple(1, VoiceLabelVerdict.ABUSIVE));
        }
    }

    @SqlContractTest
    void transcribedTracksTellFullFromPartialAndLeaveUnknownClipsOut(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqVoiceTranscriptRepository transcripts = transcripts(database, "clip");
            transcripts(database, "untouched");
            database.unitOfWork().write(() -> {
                transcripts.save(transcript("clip", 0, "target", null));
                transcripts.save(new VoiceTranscript("clip", 1, "speaches", "whisper", "en", true, true, false, false,
                    List.of(new TranscriptLine(0, 0, 1_500, "nearby", null, false, false)), NOW));
            });

            assertThat(transcripts.transcribedTracks(List.of("clip", "untouched", "missing", "n".repeat(65))))
                .containsExactly(entry("clip", Map.of(0, true, 1, false)));
        }
    }

    private static VoiceTranscript transcript(String clipId, int track, String text, @Nullable Double noSpeech) {
        return new VoiceTranscript(clipId, track, "speaches", "whisper", "en", true, true, false, true,
            List.of(new TranscriptLine(0, 0, 1_500, text, noSpeech, false, false)), NOW);
    }

    private static JooqVoiceTranscriptRepository transcripts(SqlTestDatabase database, String clipId) {
        JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
        database.unitOfWork().write(() -> clips.insert(VoiceClip.builder()
            .id(clipId)
            .targetUuid("00000000-0000-4000-8000-000000000001")
            .serverName("survival")
            .storageKey("modl_instance/voice/" + clipId + ".modlvoice")
            .status(MediaStatus.PENDING)
            .uploaderScope(ServerKeyScope.FULL)
            .reason(VoiceClipReason.REPORT)
            .requesterKind(CaptureRequesterKind.CORE)
            .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
            .createdAt(NOW)
            .build()));
        return new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(), database.jsonColumns());
    }
}
