import { useTranslation } from 'react-i18next';
import { Checkbox } from '@/components/ui/Checkbox';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import {
  LIVE_CHAT_MODES,
  LIVE_VOICE_MODES,
  LIVE_VOICE_SCOPES,
  LIVE_WATCHED_CRITERIA,
  type LiveChatModeId,
  type LiveDataFlowValue,
  type LiveVoiceModeId,
  type LiveVoiceScopeId,
  type LiveVoiceValue,
  type LiveWatchedCriterionId,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsSection } from '../../layout/SettingsSections';
import { SetupLink } from '../../layout/SetupLink';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';
import { LiveSelect } from './LiveFields';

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

const SCOPE_LABELS: Record<LiveVoiceScopeId, string> = {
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

interface VoiceAcknowledgementProps {
  accepted: boolean;
  disabled: boolean;
  onChange: (accepted: boolean) => void;
}

function VoiceAcknowledgement({ accepted, disabled, onChange }: VoiceAcknowledgementProps) {
  const { t } = useTranslation();
  return (
    <Notice variant="warning">
      <div className="space-y-2">
        <p>{t('settings.live.voice.warning')}</p>
        <div className="flex items-center gap-2">
          <Checkbox id="live-voice-acknowledge" checked={accepted} disabled={disabled}
            onCheckedChange={(checked) => { onChange(checked === true); }} />
          <Label htmlFor="live-voice-acknowledge">{t('settings.live.voice.acknowledge')}</Label>
        </div>
      </div>
    </Notice>
  );
}

interface LiveModeSectionProps {
  dataFlow: LiveDataFlowValue;
  disabled: boolean;
  chatLoggingAvailable: boolean;
  transcriptionReady: boolean;
  acknowledgementNeeded: boolean;
  acknowledged: boolean;
  onChange: (dataFlow: LiveDataFlowValue) => void;
  onAcknowledge: (acknowledged: boolean) => void;
}

export function LiveModeSection({
  dataFlow, disabled, chatLoggingAvailable, transcriptionReady, acknowledgementNeeded, acknowledged, onChange, onAcknowledge,
}: LiveModeSectionProps) {
  const { t } = useTranslation();
  const ownerOnly = useOwnerOnlyHint();
  return (
    <SettingsSection title={t('settings.live.mode.title')} hint={ownerOnly}>
      <LiveSelect
        label={t('settings.live.mode.chat')}
        hint={!chatLoggingAvailable && t('settings.needs.chatLogging')}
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
        hint={!transcriptionReady && <SetupLink page="transcription">{t('settings.needs.transcription')}</SetupLink>}
        value={dataFlow.voiceMode}
        choices={LIVE_VOICE_MODES.map((mode) => ({
          value: mode,
          label: t(VOICE_MODE_LABELS[mode]),
          unavailable: mode !== 'off' && !transcriptionReady,
        }))}
        disabled={disabled}
        onChange={(voiceMode) => { onChange({ ...dataFlow, voiceMode }); }}
      />
      {acknowledgementNeeded && <VoiceAcknowledgement accepted={acknowledged} disabled={disabled} onChange={onAcknowledge} />}
    </SettingsSection>
  );
}

interface LiveVoiceSectionProps {
  voice: LiveVoiceValue;
  transcriptionReady: boolean;
  everyoneAllowed: boolean;
  disabled: boolean;
  onChange: (voice: LiveVoiceValue) => void;
}

export function LiveVoiceSection({ voice, transcriptionReady, everyoneAllowed, disabled, onChange }: LiveVoiceSectionProps) {
  const { t } = useTranslation();
  const ownerOnly = useOwnerOnlyHint();
  return (
    <SettingsSection title={t('settings.live.voice.title')} hint={ownerOnly}>
      <LiveSelect
        label={t('settings.live.voice.scope')}
        hint={transcriptionReady && !everyoneAllowed && t('settings.live.errors.transcriptionNotLocal')}
        value={voice.scope}
        choices={LIVE_VOICE_SCOPES.map((scope) => ({
          value: scope,
          label: t(SCOPE_LABELS[scope]),
          unavailable: scope === 'everyone' && !everyoneAllowed,
        }))}
        disabled={disabled}
        onChange={(scope) => { onChange({ ...voice, scope }); }}
      />
      {LIVE_WATCHED_CRITERIA.map((criterion) => (
        <SwitchRow key={criterion} id={`live-watched-${criterion}`} label={t(CRITERION_LABELS[criterion])} checked={voice.watched[criterion]}
          disabled={disabled} onChange={(checked) => { onChange({ ...voice, watched: { ...voice.watched, [criterion]: checked } }); }} />
      ))}
    </SettingsSection>
  );
}
