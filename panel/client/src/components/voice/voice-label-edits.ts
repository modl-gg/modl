import type { VoiceClip, VoiceTrackLabel, VoiceVerdictId } from '@/hooks/data/voice-clips';

export interface LabelDraft {
  readonly verdict: VoiceVerdictId | undefined;
  readonly notes: string;
}

export type LabelEdits = ReadonlyMap<number, Partial<LabelDraft>>;

export const NO_LABEL_EDITS: LabelEdits = new Map();

function savedLabel(clip: Pick<VoiceClip, 'labels'>, trackIndex: number): VoiceTrackLabel | undefined {
  return clip.labels.find((label) => label.trackIndex === trackIndex);
}

export function shownLabel(clip: Pick<VoiceClip, 'labels'>, edits: LabelEdits, trackIndex: number): LabelDraft {
  const saved = savedLabel(clip, trackIndex);
  const edit = edits.get(trackIndex);
  return { verdict: edit?.verdict ?? saved?.verdict, notes: edit?.notes ?? saved?.notes ?? '' };
}

export function withLabelEdit(edits: LabelEdits, trackIndex: number, change: Partial<LabelDraft>): LabelEdits {
  return new Map(edits).set(trackIndex, { ...edits.get(trackIndex), ...change });
}

export function changedLabels(clip: Pick<VoiceClip, 'labels' | 'tracks'>, edits: LabelEdits): VoiceTrackLabel[] {
  return clip.tracks.flatMap(({ index: trackIndex }) => {
    const { verdict, notes: typedNotes } = shownLabel(clip, edits, trackIndex);
    if (verdict === undefined) return [];
    const notes = typedNotes.trim();
    const saved = savedLabel(clip, trackIndex);
    return saved?.verdict === verdict && saved.notes === notes ? [] : [{ trackIndex, verdict, notes }];
  });
}

export function withoutSubmitted(edits: LabelEdits, submitted: LabelEdits): LabelEdits {
  return new Map([...edits].filter(([trackIndex, edit]) => submitted.get(trackIndex) !== edit));
}
