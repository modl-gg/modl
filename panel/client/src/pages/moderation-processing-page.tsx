import { useTranslation } from 'react-i18next';
import PageContainer from '@/components/layout/PageContainer';
import { LoadFailure } from '@/components/ui/load-failure';
import { LoadingSpinner } from '@/components/ui/loading-spinner';
import { useModerationProcessing, type ModerationProcessing } from '@/hooks/data/moderation-processing';

const LIVE_VOICE_LINES: Readonly<Record<ModerationProcessing['liveVoice'], string | null>> = {
  off: null,
  measure: 'privacy.voice.liveMeasure',
  observe: 'privacy.voice.liveFlag',
};

function VoiceFacts({ facts }: { readonly facts: ModerationProcessing }) {
  const { t } = useTranslation();
  const liveLine = LIVE_VOICE_LINES[facts.liveVoice];
  if (!facts.voiceEvidence && liveLine === null) return <p>{t('privacy.voice.off')}</p>;
  const clipsKept = facts.voiceEvidence || facts.liveVoice === 'observe';
  return (
    <ul className="list-disc space-y-2 pl-5">
      {facts.voiceEvidence && (
        <>
          <li>{t('privacy.voice.window', { count: facts.voiceClipSeconds })}</li>
          <li>{t('privacy.voice.reportView', { count: facts.voiceReportContextSpeakers })}</li>
          <li>{facts.voiceCaptureContextIncluded ? t('privacy.voice.staffCapture.contextIncluded') : t('privacy.voice.staffCapture.targetOnly')}</li>
        </>
      )}
      {liveLine !== null && <li>{t(liveLine)}</li>}
      {clipsKept && (
        <>
          <li>{t('privacy.voice.clipRetention', { count: facts.voiceClipDays })}</li>
          <li>{t('privacy.voice.kept')}</li>
        </>
      )}
      <li>{t('privacy.voice.logRetention', { count: facts.voiceLogDays })}</li>
      {clipsKept && facts.transcriptionProvider !== null && <li>{t('privacy.voice.transcription', { provider: facts.transcriptionProvider })}</li>}
      {liveLine !== null && facts.transcriptionProvider !== null && (
        <li>{t('privacy.voice.liveTranscription', { provider: facts.transcriptionProvider })}</li>
      )}
    </ul>
  );
}

export default function ModerationProcessingPage() {
  const { t } = useTranslation();
  const processing = useModerationProcessing();

  return (
    <PageContainer>
      <article className="mx-auto max-w-3xl space-y-8">
        <h1 data-modl="page-title" className="text-xl font-semibold">{t('privacy.title')}</h1>
        {processing.isPending && (
          <div className="flex justify-center py-16" role="status" aria-label={t('privacy.loading')}>
            <LoadingSpinner className="h-6 w-6 text-primary" />
          </div>
        )}
        {processing.isError && <LoadFailure message={t('privacy.loadFailed')} onRetry={() => { void processing.refetch(); }} />}
        {processing.data !== undefined && (
          <>
            <section className="space-y-3">
              <h2 className="text-base font-semibold">{t('privacy.chat.title')}</h2>
              <p>{t('privacy.chat.retention', { count: processing.data.chatLogDays })}</p>
              {processing.data.chatAnalysisProvider !== null && (
                <p>{t('privacy.chat.analysis', { provider: processing.data.chatAnalysisProvider })}</p>
              )}
            </section>
            <section className="space-y-3">
              <h2 className="text-base font-semibold">{t('privacy.voice.title')}</h2>
              <VoiceFacts facts={processing.data} />
            </section>
            {processing.data.privacyContact !== '' && (
              <section className="space-y-3">
                <h2 className="text-base font-semibold">{t('privacy.contact.title')}</h2>
                <p className="whitespace-pre-line break-words">{processing.data.privacyContact}</p>
              </section>
            )}
          </>
        )}
      </article>
    </PageContainer>
  );
}
