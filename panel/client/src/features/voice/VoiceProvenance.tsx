import { useTranslation } from 'react-i18next';
import type { VoiceClip } from '@/features/voice/voice-clips';
import { formatDateWithTime } from '@/lib/time/date-utils';

const REASON_KEYS = {
  report: 'voiceClip.provenance.reasons.report',
  staff: 'voiceClip.provenance.reasons.staff',
  liveFlag: 'voiceClip.provenance.reasons.liveFlag',
} as const;

function Row({ label, value, mono = false }: { readonly label: string; readonly value: string; readonly mono?: boolean }) {
  if (value === '') return null;
  return (
    <div className="grid grid-cols-[9rem_1fr] gap-3 py-1">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className={mono ? 'break-all font-mono text-xs' : 'min-w-0 break-words'}>{value}</dd>
    </div>
  );
}

export function VoiceProvenance({ clip }: { readonly clip: VoiceClip }) {
  const { t } = useTranslation();
  const provenance = clip.provenance;
  return (
    <dl className="text-sm" data-voice-provenance>
      <Row label={t('voiceClip.provenance.server')} value={clip.serverName} />
      {provenance !== null && (
        <>
          <Row label={t('voiceClip.provenance.reason')} value={t(REASON_KEYS[provenance.reason])} />
          <Row label={t('voiceClip.provenance.requestedBy')} value={provenance.requesterName ?? ''} />
          <Row label={t('voiceClip.provenance.uploadedBy')} value={provenance.uploaderKeyName || provenance.uploaderServer} />
          <Row label={t('voiceClip.provenance.voicePlugin')} value={provenance.voicePlugin} />
          <Row label={t('voiceClip.provenance.sha256')} value={provenance.sha256} mono />
        </>
      )}
      {clip.preserved !== null && (
        <Row label={t('voiceClip.provenance.preservedBy')} value={`${clip.preserved.by}: ${clip.preserved.reason}`} />
      )}
      {clip.minimizedAt !== null && (
        <Row label={t('voiceClip.provenance.minimized')} value={formatDateWithTime(new Date(clip.minimizedAt))} />
      )}
    </dl>
  );
}
