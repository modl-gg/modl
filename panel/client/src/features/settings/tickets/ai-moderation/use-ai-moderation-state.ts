import { useTranslation } from 'react-i18next';
import {
  useAiModerationSettings,
  useSaveAiModerationSettings,
  type AiModerationConfig,
} from '@/features/settings/tickets/ai-moderation/ai-moderation-settings';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { isAiPunishmentTypeIneligible } from '@/features/settings/tickets/ai-moderation/ai-moderation';
import { needsReportTranscriptionAcknowledgement } from '@/features/settings/moderation/transcription/transcription-settings';
import { useSettingsDraft } from '../../save/use-settings-draft';

const DEFAULT_AI_MODERATION_SETTINGS: AiModerationConfig = {
  enableAIReview: false,
  enableAutomatedActions: false,
  aiPunishmentConfigs: {},
  voice: { reportTranscription: 'off', analyzeVoiceReports: false, allowAutomatedActionsFromVoice: false },
  acknowledgeReportTranscription: false,
};

export function useAiModerationDraft() {
  const { t } = useTranslation();
  const { hasPermission, isSuperAdmin } = usePermissions();
  const query = useAiModerationSettings({ enabled: hasPermission(PERMISSIONS.ADMIN_SETTINGS_VIEW) });
  const saveSettings = useSaveAiModerationSettings();
  const acknowledged = query.data?.readiness.reportTranscriptionAcknowledged ?? false;

  const acknowledgementNeeded = (value: AiModerationConfig) => needsReportTranscriptionAcknowledgement(
    value.voice.reportTranscription, acknowledged, isSuperAdmin);

  const draft = useSettingsDraft({
    snapshot: query.data,
    fallback: DEFAULT_AI_MODERATION_SETTINGS,
    valueOf: (settings) => settings.value,
    save: async (value, base) => saveSettings.mutateAsync({ base, value }),
    isValid: (value) => !acknowledgementNeeded(value) || value.acknowledgeReportTranscription,
    describeRejection: (error) => (isAiPunishmentTypeIneligible(error) ? t('settings.tickets.aiPunishmentTypeIneligible') : null),
  });
  return { draft, load: query, readiness: query.data?.readiness ?? null, acknowledgementNeeded: acknowledgementNeeded(draft.value) };
}
