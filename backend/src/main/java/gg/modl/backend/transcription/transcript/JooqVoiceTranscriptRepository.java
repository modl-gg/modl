package gg.modl.backend.transcription.transcript;

import static gg.modl.backend.database.jooq.Tables.VOICE_TRANSCRIPTS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.database.jooq.tables.records.VoiceTranscriptsRecord;
import gg.modl.backend.database.text.TextLimits;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record3;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;

@Repository
@RequiredArgsConstructor
public class JooqVoiceTranscriptRepository implements VoiceTranscriptRepository {
    private static final TypeReference<List<TranscriptLine>> LINES = new TypeReference<>() {
    };

    private final DSLContext dsl;
    private final Upserts upserts;
    private final JsonColumns json;

    @Override
    public void save(VoiceTranscript transcript) {
        VoiceTranscriptsRecord row = new VoiceTranscriptsRecord();
        row.setClipId(TextLimits.require(VOICE_TRANSCRIPTS.CLIP_ID, transcript.clipId()));
        row.setTrackIndex(transcript.trackIndex());
        row.setProvider(TextLimits.require(VOICE_TRANSCRIPTS.PROVIDER, transcript.provider()));
        row.setModel(TextLimits.require(VOICE_TRANSCRIPTS.MODEL, transcript.model()));
        row.setLanguage(TextLimits.canMatch(VOICE_TRANSCRIPTS.LANGUAGE, transcript.language()) ? transcript.language() : null);
        row.setSegmentTimestamps(transcript.segmentTimestamps());
        row.setSpeechProbability(transcript.speechProbability());
        row.setModelTranscriber(transcript.modelTranscriber());
        row.setFullTrack(transcript.fullTrack());
        row.setSegmentsJson(json.write(transcript.lines()));
        row.setCreatedAt(transcript.createdAt());
        Map<Field<?>, Object> assignments = new LinkedHashMap<>();
        assignments.put(VOICE_TRANSCRIPTS.PROVIDER, row.getProvider());
        assignments.put(VOICE_TRANSCRIPTS.MODEL, row.getModel());
        assignments.put(VOICE_TRANSCRIPTS.LANGUAGE, row.getLanguage());
        assignments.put(VOICE_TRANSCRIPTS.SEGMENT_TIMESTAMPS, row.getSegmentTimestamps());
        assignments.put(VOICE_TRANSCRIPTS.SPEECH_PROBABILITY, row.getSpeechProbability());
        assignments.put(VOICE_TRANSCRIPTS.MODEL_TRANSCRIBER, row.getModelTranscriber());
        assignments.put(VOICE_TRANSCRIPTS.FULL_TRACK, row.getFullTrack());
        assignments.put(VOICE_TRANSCRIPTS.SEGMENTS_JSON, row.getSegmentsJson());
        assignments.put(VOICE_TRANSCRIPTS.CREATED_AT, row.getCreatedAt());
        upserts.onPrimaryKey(VOICE_TRANSCRIPTS, row, assignments);
    }

    @Override
    public List<VoiceTranscript> findByClip(String clipId) {
        if (!TextLimits.canMatch(VOICE_TRANSCRIPTS.CLIP_ID, clipId)) {
            return List.of();
        }
        return dsl.selectFrom(VOICE_TRANSCRIPTS)
            .where(VOICE_TRANSCRIPTS.CLIP_ID.eq(clipId))
            .orderBy(VOICE_TRANSCRIPTS.TRACK_INDEX)
            .fetch(this::toTranscript);
    }

    @Override
    public Map<String, List<VoiceTranscript>> findByClips(Collection<String> clipIds) {
        List<VoiceTranscript> found = InClauseChunks.collect(matchable(clipIds), chunk -> dsl.selectFrom(VOICE_TRANSCRIPTS)
            .where(VOICE_TRANSCRIPTS.CLIP_ID.in(chunk))
            .orderBy(VOICE_TRANSCRIPTS.CLIP_ID, VOICE_TRANSCRIPTS.TRACK_INDEX)
            .fetch(this::toTranscript));
        Map<String, List<VoiceTranscript>> byClip = new LinkedHashMap<>();
        found.forEach(transcript -> byClip.computeIfAbsent(transcript.clipId(), ignored -> new ArrayList<>()).add(transcript));
        return byClip;
    }

    @Override
    public Map<String, Map<Integer, Boolean>> transcribedTracks(Collection<String> clipIds) {
        List<Record3<String, Integer, Boolean>> tracks = InClauseChunks.collect(matchable(clipIds), chunk -> dsl
            .select(VOICE_TRANSCRIPTS.CLIP_ID, VOICE_TRANSCRIPTS.TRACK_INDEX, VOICE_TRANSCRIPTS.FULL_TRACK)
            .from(VOICE_TRANSCRIPTS)
            .where(VOICE_TRANSCRIPTS.CLIP_ID.in(chunk))
            .fetch());
        Map<String, Map<Integer, Boolean>> byClip = new LinkedHashMap<>();
        tracks.forEach(row -> byClip.computeIfAbsent(row.value1(), ignored -> new HashMap<>())
            .put(row.value2(), Boolean.TRUE.equals(row.value3())));
        return byClip;
    }

    private static List<String> matchable(Collection<String> clipIds) {
        return clipIds.stream().distinct().filter(id -> TextLimits.canMatch(VOICE_TRANSCRIPTS.CLIP_ID, id)).toList();
    }

    @Override
    public int deleteTracks(String clipId, Collection<Integer> trackIndexes) {
        if (trackIndexes.isEmpty() || !TextLimits.canMatch(VOICE_TRANSCRIPTS.CLIP_ID, clipId)) {
            return 0;
        }
        return dsl.deleteFrom(VOICE_TRANSCRIPTS)
            .where(VOICE_TRANSCRIPTS.CLIP_ID.eq(clipId))
            .and(VOICE_TRANSCRIPTS.TRACK_INDEX.in(trackIndexes))
            .execute();
    }

    @Override
    public void moveTrack(String clipId, int fromIndex, int toIndex) {
        dsl.update(VOICE_TRANSCRIPTS)
            .set(VOICE_TRANSCRIPTS.TRACK_INDEX, toIndex)
            .where(VOICE_TRANSCRIPTS.CLIP_ID.eq(clipId))
            .and(VOICE_TRANSCRIPTS.TRACK_INDEX.eq(fromIndex))
            .execute();
    }

    private VoiceTranscript toTranscript(VoiceTranscriptsRecord row) {
        List<TranscriptLine> lines = json.read(row.getSegmentsJson(), LINES);
        return new VoiceTranscript(row.getClipId(), row.getTrackIndex(), row.getProvider(), row.getModel(), row.getLanguage(),
            Boolean.TRUE.equals(row.getSegmentTimestamps()), Boolean.TRUE.equals(row.getSpeechProbability()),
            Boolean.TRUE.equals(row.getModelTranscriber()), Boolean.TRUE.equals(row.getFullTrack()), lines == null ? List.of() : lines, row.getCreatedAt());
    }
}
