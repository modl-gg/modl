import { useTranslation } from 'react-i18next';
import { cn } from '@/lib/utils';
import type { VoiceTranscriptLine } from '@/features/voice/voice-clips';
import { formatClipTime } from './audio/voice-lanes';

interface VoiceTranscriptListProps {
  readonly lines: readonly VoiceTranscriptLine[];
  readonly speakerNames: ReadonlyMap<number, string>;
  readonly targetTracks: ReadonlySet<number>;
  readonly onSeek: (timeMs: number) => void;
}

export function VoiceTranscriptList({ lines, speakerNames, targetTracks, onSeek }: VoiceTranscriptListProps) {
  const { t } = useTranslation();
  if (lines.length === 0) return null;
  return (
    <section className="space-y-1" data-voice-transcript>
      <h3 className="text-sm font-medium">{t('voiceClip.transcript.title')}</h3>
      <ol className="space-y-0.5">
        {lines.map((line) => (
          <li key={`${String(line.trackIndex)}:${String(line.segmentIndex)}`}>
            <button
              type="button"
              onClick={() => { onSeek(line.startMs); }}
              className={cn(
                'grid w-full grid-cols-[3.5rem_8rem_1fr] gap-2 rounded px-1 py-0.5 text-left text-sm hover:bg-muted/60',
                line.faint && 'text-muted-foreground',
              )}
              data-voice-transcript-line
            >
              <span className="font-mono text-xs tabular-nums text-muted-foreground">{formatClipTime(line.startMs)}</span>
              <span className={cn('truncate text-xs', targetTracks.has(line.trackIndex) ? 'font-medium' : 'text-muted-foreground')}>
                {speakerNames.get(line.trackIndex) ?? t('common.unknown')}
              </span>
              <span className="wrap-anywhere">{line.text}</span>
            </button>
          </li>
        ))}
      </ol>
    </section>
  );
}
