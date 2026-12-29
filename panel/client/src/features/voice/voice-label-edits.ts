import type { VoiceClip, VoiceTrackLabel, VoiceVerdictId } from '@/features/voice/voice-clips';

export interface LabelDraft {
  readonly verdict: VoiceVerdictId | undefined;
  readonly notes: string;
}

export type LabelEdits = ReadonlyMap<string, Partial<LabelDraft>>;

type LabelledClip = Pick<VoiceClip, 'labels' | 'tracks'>;

export const NO_LABEL_EDITS: LabelEdits = new Map();

function speakerTrackKey(tracks: LabelledClip['tracks'], trackIndex: number): string {
  const track = tracks.find((candidate) => candidate.index === trackIndex);
  if (track === undefined) return '';
  const position = tracks.filter((other) => other.speakerUuid === track.speakerUuid && other.index < trackIndex).length;
  return `${track.speakerUuid}/${String(position)}`;
}

function savedLabel(clip: LabelledClip, trackIndex: number): VoiceTrackLabel | undefined {
  return clip.labels.find((label) => label.trackIndex === trackIndex);
}

export function shownLabel(clip: LabelledClip, edits: LabelEdits, trackIndex: number): LabelDraft {
  const saved = savedLabel(clip, trackIndex);
  const edit = edits.get(speakerTrackKey(clip.tracks, trackIndex));
  return { verdict: edit?.verdict ?? saved?.verdict, notes: edit?.notes ?? saved?.notes ?? '' };
}

export function withLabelEdit(clip: LabelledClip, edits: LabelEdits, trackIndex: number, change: Partial<LabelDraft>): LabelEdits {
  const key = speakerTrackKey(clip.tracks, trackIndex);
  return new Map(edits).set(key, { ...edits.get(key), ...change });
}

export function changedLabels(clip: LabelledClip, edits: LabelEdits): VoiceTrackLabel[] {
  return clip.tracks.flatMap(({ index: trackIndex }) => {
    const { verdict, notes: typedNotes } = shownLabel(clip, edits, trackIndex);
    if (verdict === undefined) return [];
    const notes = typedNotes.trim();
    const saved = savedLabel(clip, trackIndex);
    return saved?.verdict === verdict && saved.notes === notes ? [] : [{ trackIndex, verdict, notes }];
  });
}

export function withoutSubmitted(edits: LabelEdits, submitted: LabelEdits): LabelEdits {
  return new Map([...edits].filter(([key, edit]) => submitted.get(key) !== edit));
}
