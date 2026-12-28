package gg.modl.backend.transcription.transcript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.transcription.job.JooqTranscriptionJobRepository;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoicePluginName;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.JooqVoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipSnapshots;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class ClipTranscriptsContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String CLIP = "clip";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theTranscriptsOfEveryTargetTrackCarryTheirIndexInTheSharedFile(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ClipTranscripts transcripts = transcripts(database, 0, 1, 2);

            assertThat(transcripts.sharedTargetTranscripts(CLIP))
                .extracting(VoiceTranscript::trackIndex, transcript -> transcript.lines().getFirst().text())
                .containsExactly(tuple(0, "words of track 0"), tuple(1, "words of track 2"));
        }
    }

    @SqlContractTest
    void aTargetTrackWithoutATranscriptKeepsItsPlace(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            assertThat(transcripts(database, 1, 2).sharedTargetTranscripts(CLIP))
                .extracting(VoiceTranscript::trackIndex, transcript -> transcript.lines().getFirst().text())
                .containsExactly(tuple(1, "words of track 2"));
        }
    }

    private static ClipTranscripts transcripts(SqlTestDatabase database, int... transcribedTracks) {
        JooqVoiceClipRepository clips = new JooqVoiceClipRepository(database.dsl(), database.dialect(), database.childRows());
        JooqVoiceTranscriptRepository transcripts = new JooqVoiceTranscriptRepository(database.dsl(), database.upserts(),
            database.jsonColumns());
        MediaUploadClaim claim = new MediaUploadClaim(CLIP, NOW.plusSeconds(120));
        database.unitOfWork().write(() -> {
            clips.insert(VoiceClip.builder()
                .id(CLIP)
                .targetUuid(VoiceTestClips.TARGET)
                .serverName("survival")
                .storageKey("modl_instance/voice/clip.modlvoice")
                .status(MediaStatus.PENDING)
                .uploaderScope(ServerKeyScope.FULL)
                .reason(VoiceClipReason.REPORT)
                .requesterKind(CaptureRequesterKind.CORE)
                .voicePlugin(VoicePluginName.SIMPLE_VOICE_CHAT)
                .createdAt(NOW)
                .build());
            clips.claimUpload(claim, NOW);
            clips.completeUpload(claim, new UploadedFile("modl_instance/voice/clip.modlvoice", 900),
                new ValidatedVoiceClip("a".repeat(64), NOW.minusMillis(2_000), 2_000, 1, List.of(
                    new VoiceClipSpeaker(0, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 400),
                    new VoiceClipSpeaker(1, VoiceTestClips.REPORTER, VoiceSpeakerRole.REPORTER, 400),
                    new VoiceClipSpeaker(2, VoiceTestClips.TARGET, VoiceSpeakerRole.TARGET, 400)), "Target"));
            Arrays.stream(transcribedTracks).forEach(track -> transcripts.save(new VoiceTranscript(CLIP, track, "speaches", "whisper",
                "en", true, true, false, true, List.of(new TranscriptLine(0, 0, 500, "words of track " + track, 0.1, false, false)), NOW)));
        });
        return new ClipTranscripts(transcripts, new JooqTranscriptionJobRepository(database.dsl(), database.insertIfAbsent()),
            new VoiceClipSnapshots(clips, database.unitOfWork()));
    }
}
