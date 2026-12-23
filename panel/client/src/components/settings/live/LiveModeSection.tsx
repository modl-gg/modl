import { useTranslation } from 'react-i18next';
import { LIVE_CHAT_MODES, type LiveChatModeId, type LiveDataFlowValue } from '@/hooks/data/live-moderation';
import { SettingsSection } from '../layout/SettingsSections';
import { LiveSelect } from './LiveFields';

const CHAT_MODE_LABELS: Record<LiveChatModeId, string> = {
  off: 'settings.live.mode.off',
  measure: 'settings.live.mode.measure',
  observe: 'settings.live.mode.observe',
  act: 'settings.live.mode.act',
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
    </SettingsSection>
  );
}
