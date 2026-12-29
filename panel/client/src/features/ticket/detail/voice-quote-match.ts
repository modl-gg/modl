import type { VoiceTrackInfo, VoiceTranscriptLine } from '@/features/voice/voice-clips';

export interface VoiceQuoteTarget {
  readonly speakerUuid: string;
  readonly lineKey: string;
}

export interface MatchedVoiceQuote {
  readonly track: VoiceTrackInfo;
  readonly line: VoiceTranscriptLine;
}

export function matchVoiceQuote(
  quote: VoiceQuoteTarget,
  tracks: readonly VoiceTrackInfo[],
  lines: readonly VoiceTranscriptLine[],
): MatchedVoiceQuote | null {
  const track = tracks.find((candidate) => candidate.speakerUuid === quote.speakerUuid);
  if (track === undefined) return null;
  const line = lines.find((entry) => entry.trackIndex === track.index && entry.lineKey === quote.lineKey);
  return line === undefined ? null : { track, line };
}
