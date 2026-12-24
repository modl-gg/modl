import type { AiModerationConfig, VersionedAiModeration } from '@/hooks/data/settings';
import { sameValue } from './settings-save-model.ts';

export type AiModerationPatch = (base: VersionedAiModeration, value: AiModerationConfig) => Promise<VersionedAiModeration>;

export interface AiModerationPatches {
  dataFlow: AiModerationPatch;
  policy: AiModerationPatch;
}

function changesDataFlow(base: AiModerationConfig, next: AiModerationConfig): boolean {
  return next.acknowledgeReportTranscription
    || next.voice.reportTranscription !== base.voice.reportTranscription
    || next.voice.analyzeVoiceReports !== base.voice.analyzeVoiceReports;
}

function changesPolicy(base: AiModerationConfig, next: AiModerationConfig): boolean {
  return next.enableAIReview !== base.enableAIReview
    || next.enableAutomatedActions !== base.enableAutomatedActions
    || next.voice.allowAutomatedActionsFromVoice !== base.voice.allowAutomatedActionsFromVoice
    || !sameValue(next.aiPunishmentConfigs, base.aiPunishmentConfigs);
}

export async function saveAiModeration(
  base: VersionedAiModeration,
  value: AiModerationConfig,
  patches: AiModerationPatches,
): Promise<VersionedAiModeration> {
  if (!changesDataFlow(base.value, value)) {
    return patches.policy(base, value);
  }
  const saved = await patches.dataFlow(base, value);
  return changesPolicy(saved.value, value) ? patches.policy(saved, value) : saved;
}
