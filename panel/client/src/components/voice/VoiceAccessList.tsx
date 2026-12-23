import { useTranslation } from 'react-i18next';
import { keyByContent } from '@/components/ui/stable-keys';
import type { VoiceAccessEntry } from '@/hooks/data/voice-clips';
import { formatDateWithTime } from '@/utils/date-utils';

const ACCESS_KEYS = {
  play: 'voiceClip.access.play',
  download: 'voiceClip.access.download',
  transcript: 'voiceClip.access.transcript',
} as const;

export function VoiceAccessList({ entries }: { readonly entries: readonly VoiceAccessEntry[] }) {
  const { t } = useTranslation();
  if (entries.length === 0) return null;
  return (
    <section className="space-y-1" data-voice-access>
      <h3 className="text-sm font-medium">{t('voiceClip.access.title')}</h3>
      <ul className="max-h-40 space-y-0.5 overflow-y-auto text-xs text-muted-foreground">
        {keyByContent(entries, (entry) => `${String(entry.accessedAt)}-${entry.staffName}-${entry.access}`).map(({ key, item: entry }) => (
          <li key={key}>
            {[entry.staffName, t(ACCESS_KEYS[entry.access]), entry.accessedAt === null ? '' : formatDateWithTime(new Date(entry.accessedAt))]
              .filter((part) => part !== '').join(' · ')}
          </li>
        ))}
      </ul>
    </section>
  );
}
