import { useTranslation } from 'react-i18next';
import { Notice } from '@/components/ui/Notice';
import { useTranscriptionSettings, type TranscriptionSettingsState } from '@/features/settings/moderation/transcription/use-transcription-settings';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { TranscriptionConnectionForm } from './TranscriptionConnectionForm';
import { TranscriptionHintsSection } from './TranscriptionHintsSection';
import { TranscriptionLimitsSection } from './TranscriptionLimitsSection';
import { TRANSCRIPTION_READINESS_MESSAGES } from './transcription-messages';

function TranscriptionStatusNotices({ state }: { state: TranscriptionSettingsState }) {
  const { t } = useTranslation();
  const { managed, readiness, health } = state;
  const isManaged = managed.provider || managed.apiKey || managed.model || managed.baseUrl;
  const active = state.activeProvider !== null || isManaged;

  return (
    <>
      {active && readiness !== 'ready' && <Notice variant="warning">{t(TRANSCRIPTION_READINESS_MESSAGES[readiness])}</Notice>}
      {isManaged && <Notice variant="info">{t('settings.transcription.managed')}</Notice>}
      {readiness === 'ready' && health.pausedUntil !== null && (
        <Notice variant="warning">{t('settings.transcription.paused', { time: formatDateWithTime(health.pausedUntil) })}</Notice>
      )}
    </>
  );
}

export default function TranscriptionSettings() {
  const load = useTranscriptionSettings(true);
  const state = load.data;

  if (state === undefined) return <SettingsLoadPlaceholder loads={[load]} />;

  return (
    <SettingsSections>
      <SettingsSection>
        <TranscriptionStatusNotices state={state} />
        <TranscriptionConnectionForm state={state} />
      </SettingsSection>
      <TranscriptionLimitsSection settings={state} />
      <TranscriptionHintsSection settings={state} />
    </SettingsSections>
  );
}
