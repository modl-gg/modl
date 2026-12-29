import type { AiReadinessId } from '@/features/settings/moderation/ai-connection/ai';
import { classifyTranscriptionSaveFailure, type TranscriptionSaveErrorId } from '@/features/settings/moderation/transcription/use-transcription-settings';
import { aiErrorMessageKey } from '../ai-connection/ai-messages';

export const TRANSCRIPTION_READINESS_MESSAGES: Record<Exclude<AiReadinessId, 'ready'>, string> = {
  notConfigured: 'settings.transcription.readiness.notConfigured',
  keyMissing: 'settings.transcription.readiness.keyMissing',
  modelMissing: 'settings.transcription.readiness.modelMissing',
  baseUrlInvalid: 'settings.transcription.readiness.baseUrlInvalid',
  configProviderMissing: 'settings.transcription.readiness.configProviderMissing',
  configProviderUnknown: 'settings.transcription.readiness.configProviderUnknown',
};

const ERROR_MESSAGES: Record<TranscriptionSaveErrorId, string> = {
  notReady: 'settings.transcription.error.notReady',
  managedByConfig: 'settings.transcription.error.managedByConfig',
  providerUnknown: 'settings.transcription.error.providerUnknown',
  limitsInvalid: 'settings.transcription.error.limitsInvalid',
  languageInvalid: 'settings.transcription.error.languageInvalid',
  hintsInvalid: 'settings.transcription.error.hintsInvalid',
  acknowledgementRequired: 'settings.transcription.error.acknowledgementRequired',
};

export function transcriptionErrorMessageKey(error: unknown, fallbackKey: string): string {
  const reason = classifyTranscriptionSaveFailure(error);
  return reason === null ? aiErrorMessageKey(error, fallbackKey) : ERROR_MESSAGES[reason];
}
