import { classifyScreeningSaveFailure, type ScreeningSaveErrorId } from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { aiErrorMessageKey } from '../../ai-connection/ai-messages';

const ERROR_MESSAGES: Record<ScreeningSaveErrorId, string> = {
  notReady: 'settings.screening.error.notReady',
  managedByConfig: 'settings.screening.error.managedByConfig',
  limitsInvalid: 'settings.screening.error.limitsInvalid',
  acknowledgementRequired: 'settings.screening.error.acknowledgementRequired',
};

export function screeningErrorMessageKey(error: unknown, fallbackKey: string): string {
  const reason = classifyScreeningSaveFailure(error);
  return reason === null ? aiErrorMessageKey(error, fallbackKey) : ERROR_MESSAGES[reason];
}
