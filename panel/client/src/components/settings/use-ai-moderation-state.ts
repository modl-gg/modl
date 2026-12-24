import { useTranslation } from 'react-i18next';
import { turnsReportTranscriptionOn, useAiModerationSettings, useSaveAiModerationSettings, type AiModerationConfig } from '@/hooks/data/settings';
import { PERMISSIONS, usePermissions } from '@/hooks/use-permissions';
import { isAiPunishmentTypeIneligible } from '@/lib/ai-moderation';
import { useSettingsDraft } from './save/use-settings-draft';

const DEFAULT_AI_MODERATION_SETTINGS: AiModerationConfig = {
  enableAIReview: false,
  enableAutomatedActions: false,
  aiPunishmentConfigs: {},
  voice: { reportTranscription: 'off', analyzeVoiceReports: false, allowAutomatedActionsFromVoice: false },
  acknowledgeReportTranscription: false,
};

export function useAiModerationDraft() {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const query = useAiModerationSettings({ enabled: hasPermission(PERMISSIONS.ADMIN_SETTINGS_VIEW) });
  const saveSettings = useSaveAiModerationSettings();
  const acknowledged = query.data?.readiness.reportTranscriptionAcknowledged ?? false;
  const persistedMode = query.data?.value.voice.reportTranscription ?? 'off';

  const draft = useSettingsDraft({
    snapshot: query.data,
    fallback: DEFAULT_AI_MODERATION_SETTINGS,
    valueOf: (settings) => settings.value,
    save: async (value, base) => saveSettings.mutateAsync({ base, value }),
    isValid: (value) => !turnsReportTranscriptionOn(persistedMode, value.voice.reportTranscription) || acknowledged
      || value.acknowledgeReportTranscription,
    describeRejection: (error) => (isAiPunishmentTypeIneligible(error) ? t('settings.tickets.aiPunishmentTypeIneligible') : null),
  });
  return { draft, load: query, readiness: query.data?.readiness ?? null, persistedMode };
}
