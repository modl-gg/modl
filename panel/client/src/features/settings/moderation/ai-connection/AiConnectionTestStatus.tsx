import { useTranslation } from 'react-i18next';
import { Notice } from '@/components/ui/Notice';
import type { AiFailureId } from '@/features/settings/moderation/ai-connection/ai';
import { checkPassed, type CheckOutcome } from '@/features/settings/save/use-check-outcome';
import { aiErrorMessageKey, FAILURE_MESSAGES } from './ai-messages';

export interface ConnectionTestResult {
  success: boolean;
  failure: AiFailureId | null;
}

type ErrorMessageKey = (error: unknown, fallbackKey: string) => string;

export function aiConnectionTestPassed(outcome: CheckOutcome<ConnectionTestResult> | null, verified: boolean): boolean | null {
  if (outcome === null) return verified ? true : null;
  return checkPassed(outcome, (result) => result.success);
}

function failureKey(outcome: CheckOutcome<ConnectionTestResult>, errorMessageKey: ErrorMessageKey): string | null {
  if (outcome.kind === 'error') return errorMessageKey(outcome.error, 'settings.ai.failure.providerError');
  return outcome.result.success ? null : FAILURE_MESSAGES[outcome.result.failure ?? 'providerError'];
}

interface AiConnectionTestFailureProps {
  outcome: CheckOutcome<ConnectionTestResult> | null;
  errorMessageKey?: ErrorMessageKey;
}

export function AiConnectionTestFailure({ outcome, errorMessageKey = aiErrorMessageKey }: AiConnectionTestFailureProps) {
  const { t } = useTranslation();
  const key = outcome === null ? null : failureKey(outcome, errorMessageKey);
  if (key === null) return null;
  return <Notice variant="error" announce>{t(key)}</Notice>;
}
