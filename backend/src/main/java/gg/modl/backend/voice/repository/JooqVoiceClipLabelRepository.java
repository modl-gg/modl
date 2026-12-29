package gg.modl.backend.voice.repository;

import static gg.modl.backend.database.jooq.Tables.VOICE_CLIP_LABELS;

import gg.modl.backend.database.Upserts;
import gg.modl.backend.database.jooq.tables.records.VoiceClipLabelsRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceLabelVerdict;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqVoiceClipLabelRepository implements VoiceClipLabelRepository {
    private final DSLContext dsl;
    private final Upserts upserts;

    @Override
    public void save(VoiceClipLabel label) {
        VoiceClipLabelsRecord row = new VoiceClipLabelsRecord();
        row.setClipId(TextLimits.require(VOICE_CLIP_LABELS.CLIP_ID, label.clipId()));
        row.setTrackIndex(label.trackIndex());
        row.setVerdict(TextLimits.require(VOICE_CLIP_LABELS.VERDICT, label.verdict().name()));
        row.setNotes(TextLimits.require(VOICE_CLIP_LABELS.NOTES, label.notes()));
        row.setLabelledBy(TextLimits.require(VOICE_CLIP_LABELS.LABELLED_BY, label.labelledBy()));
        row.setLabelledAt(label.labelledAt());
        upserts.onPrimaryKey(VOICE_CLIP_LABELS, row, Map.of(
            VOICE_CLIP_LABELS.VERDICT, row.getVerdict(),
            VOICE_CLIP_LABELS.NOTES, row.getNotes(),
            VOICE_CLIP_LABELS.LABELLED_BY, row.getLabelledBy(),
            VOICE_CLIP_LABELS.LABELLED_AT, row.getLabelledAt()));
    }

    @Override
    public List<VoiceClipLabel> findByClip(String clipId) {
        if (!TextLimits.canMatch(VOICE_CLIP_LABELS.CLIP_ID, clipId)) {
            return List.of();
        }
        return dsl.selectFrom(VOICE_CLIP_LABELS)
            .where(VOICE_CLIP_LABELS.CLIP_ID.eq(clipId))
            .orderBy(VOICE_CLIP_LABELS.TRACK_INDEX)
            .fetch(row -> new VoiceClipLabel(row.getClipId(), row.getTrackIndex(), VoiceLabelVerdict.valueOf(row.getVerdict()),
                row.getNotes(), row.getLabelledBy(), row.getLabelledAt()));
    }

    @Override
    public int deleteTracks(String clipId, Collection<Integer> trackIndexes) {
        if (trackIndexes.isEmpty() || !TextLimits.canMatch(VOICE_CLIP_LABELS.CLIP_ID, clipId)) {
            return 0;
        }
        return dsl.deleteFrom(VOICE_CLIP_LABELS)
            .where(VOICE_CLIP_LABELS.CLIP_ID.eq(clipId))
            .and(VOICE_CLIP_LABELS.TRACK_INDEX.in(trackIndexes))
            .execute();
    }

    @Override
    public void moveTrack(String clipId, int fromIndex, int toIndex) {
        dsl.update(VOICE_CLIP_LABELS)
            .set(VOICE_CLIP_LABELS.TRACK_INDEX, toIndex)
            .where(VOICE_CLIP_LABELS.CLIP_ID.eq(clipId))
            .and(VOICE_CLIP_LABELS.TRACK_INDEX.eq(fromIndex))
            .execute();
    }
}
