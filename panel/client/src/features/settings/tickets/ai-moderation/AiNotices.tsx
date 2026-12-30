import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { Notice } from '@/components/ui/Notice';
import { usePermissions } from '@/app/session/use-permissions';
import { useAiSettings, useAiStatus, type AiHealthState, type AiModelWarningId, type AiSettingsState, type AiStatus } from '@/features/settings/moderation/ai-connection/ai';
import { formatCalendarDay, formatDateWithTime } from '@/lib/time/date-utils';
import { FAILURE_MESSAGES, READINESS_MESSAGES } from '../../moderation/ai-connection/ai-messages';

const WARNING_MESSAGES: Record<AiModelWarningId, string> = {
  deprecated: 'settings.ai.health.deprecated',
  retiring: 'settings.ai.health.retiring',
  notListed: 'settings.ai.health.notListed',
};

function failedSinceLastSuccess({ lastFailureAt, lastSuccessAt }: AiHealthState): boolean {
  if (lastFailureAt === null) return false;
  return lastSuccessAt === null || Date.parse(lastFailureAt) > Date.parse(lastSuccessAt);
}

function healthNotices(t: TFunction, { health }: AiSettingsState): string[] {
  const notices: string[] = [];
  if (health.pausedUntil !== null) notices.push(t('settings.ai.health.paused', { time: formatDateWithTime(health.pausedUntil) }));
  if (health.lastFailure !== null && failedSinceLastSuccess(health)) {
    notices.push(t('settings.ai.health.lastFailure', { reason: t(FAILURE_MESSAGES[health.lastFailure]) }));
  }
  if (health.modelWarning !== null) {
    notices.push(t(WARNING_MESSAGES[health.modelWarning], {
      date: health.modelRetiresOn === null ? '' : formatCalendarDay(health.modelRetiresOn),
    }));
  }
  return notices;
}

function viewerWarnings(t: TFunction, status: AiStatus | undefined): string[] {
  return status === undefined || status.readiness === 'ready' ? [] : [t(READINESS_MESSAGES[status.readiness])];
}

function ownerWarnings(t: TFunction, state: AiSettingsState | undefined): string[] {
  if (state === undefined || (state.activeProvider === null && !isManaged(state))) return [];
  return state.readiness === 'ready' ? healthNotices(t, state) : [t(READINESS_MESSAGES[state.readiness])];
}

function isManaged({ managed }: AiSettingsState): boolean {
  return managed.provider || managed.apiKey || managed.model || managed.baseUrl;
}

export function AiWarnings() {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const settings = useAiSettings(isSuperAdmin);
  const status = useAiStatus(!isSuperAdmin);
  const warnings = isSuperAdmin ? ownerWarnings(t, settings.data) : viewerWarnings(t, status.data);
  if (warnings.length === 0) return null;
  return (
    <div className="space-y-2">
      {warnings.map((warning) => <Notice key={warning} variant="warning">{warning}</Notice>)}
    </div>
  );
}

export function AiManagedNotice({ state }: { state: AiSettingsState }) {
  const { t } = useTranslation();
  return isManaged(state) && <Notice variant="info">{t('settings.ai.managed')}</Notice>;
}
