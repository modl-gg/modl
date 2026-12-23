import { useTranslation } from 'react-i18next';
import {
  LIVE_CHAT_MODES,
  LIVE_VOICE_MODES,
  LIVE_VOICE_SCOPES,
  LIVE_WATCHED_CRITERIA,
  type LiveChatModeId,
  type LiveDataFlowValue,
  type LiveVoiceModeId,
  type LiveVoiceScopeId,
  type LiveWatchedCriterionId,
} from '@/hooks/data/live-moderation';
import { SettingsSection } from '../layout/SettingsSections';
import { LiveSelect, LiveSwitch } from './LiveFields';

const CHAT_MODE_LABELS: Record<LiveChatModeId, string> = {
  off: 'settings.live.mode.off',
  measure: 'settings.live.mode.measure',
  observe: 'settings.live.mode.observe',
  act: 'settings.live.mode.act',
};

const VOICE_MODE_LABELS: Record<LiveVoiceModeId, string> = {
  off: 'settings.live.mode.off',
  measure: 'settings.live.mode.measure',
  observe: 'settings.live.mode.observe',
};

const VOICE_SCOPE_LABELS: Record<LiveVoiceScopeId, string> = {
  watched: 'settings.live.voice.scopeWatched',
  everyone: 'settings.live.voice.scopeEveryone',
};

const CRITERION_LABELS: Record<LiveWatchedCriterionId, string> = {
  staffList: 'settings.live.voice.staffList',
  liveTextFlags: 'settings.live.voice.liveTextFlags',
  repeatedReports: 'settings.live.voice.repeatedReports',
  recentMutes: 'settings.live.voice.recentMutes',
  newAccounts: 'settings.live.voice.newAccounts',
};

interface LiveDataFlowProps {
  dataFlow: LiveDataFlowValue;
  disabled: boolean;
  onChange: (dataFlow: LiveDataFlowValue) => void;
}

interface LiveModeSectionProps extends LiveDataFlowProps {
  chatLoggingAvailable: boolean;
}

export function LiveModeSection({ dataFlow, disabled, chatLoggingAvailable, onChange }: LiveModeSectionProps) {
  const { t } = useTranslation();
  return (
    <SettingsSection title={t('settings.live.mode.title')}>
      <LiveSelect
        label={t('settings.live.mode.chat')}
        value={dataFlow.chatMode}
        choices={LIVE_CHAT_MODES.map((mode) => ({
          value: mode,
          label: t(CHAT_MODE_LABELS[mode]),
          unavailable: mode !== 'off' && !chatLoggingAvailable,
        }))}
        disabled={disabled}
        onChange={(chatMode) => { onChange({ ...dataFlow, chatMode }); }}
      />
      <LiveSelect
        label={t('settings.live.mode.voice')}
        value={dataFlow.voiceMode}
        choices={LIVE_VOICE_MODES.map((mode) => ({ value: mode, label: t(VOICE_MODE_LABELS[mode]) }))}
        disabled={disabled}
        onChange={(voiceMode) => { onChange({ ...dataFlow, voiceMode }); }}
      />
    </SettingsSection>
  );
}

export function LiveVoiceSection({ dataFlow, disabled, onChange }: LiveDataFlowProps) {
  const { t } = useTranslation();
  if (dataFlow.voiceMode === 'off') return null;
  const voice = dataFlow.voice;
  return (
    <SettingsSection title={t('settings.live.voice.title')}>
      <LiveSelect
        label={t('settings.live.voice.scope')}
        value={voice.scope}
        choices={LIVE_VOICE_SCOPES.map((scope) => ({ value: scope, label: t(VOICE_SCOPE_LABELS[scope]) }))}
        disabled={disabled}
        onChange={(scope) => { onChange({ ...dataFlow, voice: { ...voice, scope } }); }}
      />
      {voice.scope === 'watched' && LIVE_WATCHED_CRITERIA.map((criterion) => (
        <LiveSwitch
          key={criterion}
          id={`live-voice-${criterion}`}
          label={t(CRITERION_LABELS[criterion])}
          checked={voice.watched[criterion]}
          disabled={disabled}
          onChange={(checked) => { onChange({ ...dataFlow, voice: { ...voice, watched: { ...voice.watched, [criterion]: checked } } }); }}
        />
      ))}
    </SettingsSection>
  );
}
