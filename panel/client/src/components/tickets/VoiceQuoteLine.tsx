import { useTranslation } from 'react-i18next';
import { useOpenVoiceClip } from '@/components/voice/use-voice-dialog';
import { formatClipTime } from '@/components/voice/voice-lanes';
import { useVoiceClip, useVoiceTranscript } from '@/hooks/data/voice-clips';
import { describeError, isForbiddenError } from '@/lib/http-error';
import { matchVoiceQuote, type VoiceQuoteTarget } from './voice-quote-match';

interface VoiceQuote extends VoiceQuoteTarget {
  readonly clipId: string;
}

function VoiceQuoteNotice({ text, testId }: { text: string; testId: string }) {
  return <blockquote className="border-l-2 pl-3 text-sm italic text-muted-foreground" data-testid={testId}>{text}</blockquote>;
}

export function VoiceQuoteLine({ quote }: { quote: VoiceQuote }) {
  const { t } = useTranslation();
  const openVoiceClip = useOpenVoiceClip();
  const clip = useVoiceClip(quote.clipId);
  const transcript = useVoiceTranscript(quote.clipId, clip.data?.status === 'complete');
  const failure = clip.error ?? transcript.error;
  if (failure !== null) {
    if (isForbiddenError(failure)) return null;
    return <VoiceQuoteNotice text={describeError(failure, t('ticket.ai.voiceQuoteLoadFailed'))} testId="ai-quote-failed" />;
  }
  if (clip.isPending || (clip.data?.status === 'complete' && transcript.isPending)) return null;
  const match = matchVoiceQuote(quote, clip.data?.tracks ?? [], transcript.data?.lines ?? []);
  if (match === null) {
    return <VoiceQuoteNotice text={t('ticket.ai.voiceQuoteRemoved')} testId="ai-quote-removed" />;
  }
  const { track, line } = match;
  return (
    <blockquote className="border-l-2 pl-3 text-sm text-muted-foreground wrap-anywhere" data-testid="ai-quote">
      <button type="button" className="text-left hover:text-foreground" onClick={() => { openVoiceClip(quote.clipId, line.startMs); }}>
        <span className="mr-2 font-mono text-xs tabular-nums">{formatClipTime(line.startMs)}</span>
        <span className="font-semibold">{track.speakerName}: </span>
        {line.text}
      </button>
    </blockquote>
  );
}
