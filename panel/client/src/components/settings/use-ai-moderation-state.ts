import { useTranslation } from 'react-i18next';
import { useAiModerationSettings, useSaveAiModerationSettings, type AiModerationConfig } from '@/hooks/data/settings';
import { PERMISSIONS, usePermissions } from '@/hooks/use-permissions';
import { isAiPunishmentTypeIneligible } from '@/lib/ai-moderation';
import { useVersionedSettingsDraft } from './save/use-settings-draft';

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

  const draft = useVersionedSettingsDraft({
    persisted: query.data,
    fallback: DEFAULT_AI_MODERATION_SETTINGS,
    save: saveSettings.mutateAsync,
    isValid: (value) => value.voice.reportTranscription === 'off' || acknowledged || value.acknowledgeReportTranscription,
    describeRejection: (error) => (isAiPunishmentTypeIneligible(error) ? t('settings.tickets.aiPunishmentTypeIneligible') : null),
  });
  return { draft, load: query, readiness: query.data?.readiness ?? null };
}
