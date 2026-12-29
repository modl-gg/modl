import type { AiModerationConfig, VersionedAiModeration } from '@/features/settings/tickets/ai-moderation/ai-moderation-settings';
import { sameValue } from '../../save/settings-save-model.ts';
import { steppedSave, type SteppedSave } from '../../save/stepped-save.ts';

export type AiModerationPatch = (base: VersionedAiModeration, value: AiModerationConfig) => Promise<VersionedAiModeration>;

export interface AiModerationPatches {
  dataFlow: AiModerationPatch;
  policy: AiModerationPatch;
}

function changesDataFlow({ value: stored, readiness }: VersionedAiModeration, next: AiModerationConfig): boolean {
  return (next.acknowledgeReportTranscription && !readiness.reportTranscriptionAcknowledged)
    || next.voice.reportTranscription !== stored.voice.reportTranscription
    || next.voice.analyzeVoiceReports !== stored.voice.analyzeVoiceReports;
}

function changesPolicy({ value: stored }: VersionedAiModeration, next: AiModerationConfig): boolean {
  return next.enableAIReview !== stored.enableAIReview
    || next.enableAutomatedActions !== stored.enableAutomatedActions
    || next.voice.allowAutomatedActionsFromVoice !== stored.voice.allowAutomatedActionsFromVoice
    || !sameValue(next.aiPunishmentConfigs, stored.aiPunishmentConfigs);
}

export function aiModerationSave({ dataFlow, policy }: AiModerationPatches): SteppedSave<VersionedAiModeration, AiModerationConfig> {
  return steppedSave({
    steps: [
      { needed: changesDataFlow, send: dataFlow },
      { needed: changesPolicy, send: policy },
    ],
    confirmUnchanged: policy,
  });
}
