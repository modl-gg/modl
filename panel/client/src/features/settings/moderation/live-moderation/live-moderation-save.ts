import { create } from '@bufbuild/protobuf';
import { LiveMatchMode, LiveRuleAction, LiveVoiceScope } from '@proto/modl/v1/live_moderation_pb.ts';
import {
  LiveAlertKind,
  LiveOutcomeMode,
  UpdateLiveModerationSettingsRequestSchema,
  type UpdateLiveModerationSettingsRequest,
} from '@proto/modl/v1/live_moderation_panel_pb.ts';
import {
  acknowledgementInputs,
  acknowledgementRequest,
  type AcknowledgementRequirements,
} from '@/features/settings/moderation/acknowledgements';
import type {
  LiveHeuristicValue,
  LiveMatchModeId,
  LiveModerationValue,
  LiveOutcomeModeId,
  LivePolicyValue,
  LiveRuleActionId,
  LiveRulesValue,
  LiveVoiceScopeId,
  VersionedLiveModeration,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { WIRE_CHAT_MODES, WIRE_VOICE_MODES } from '@/features/settings/moderation/live-moderation/live-moderation-modes';
import { sameValue } from '../../save/settings-save-model.ts';

const WIRE_VOICE_SCOPES: Readonly<Record<LiveVoiceScopeId, LiveVoiceScope>> = {
  watched: LiveVoiceScope.WATCHED,
  everyone: LiveVoiceScope.EVERYONE,
};

const WIRE_RULE_ACTIONS: Readonly<Record<LiveRuleActionId, LiveRuleAction>> = {
  off: LiveRuleAction.OFF,
  flag: LiveRuleAction.FLAG,
  warn: LiveRuleAction.WARN,
  block: LiveRuleAction.BLOCK,
};

const WIRE_MATCH_MODES: Readonly<Record<LiveMatchModeId, LiveMatchMode>> = {
  wholeWord: LiveMatchMode.WHOLE_WORD,
  anywhere: LiveMatchMode.ANYWHERE,
  prefix: LiveMatchMode.PREFIX,
  suffix: LiveMatchMode.SUFFIX,
};

const WIRE_OUTCOME_MODES: Readonly<Record<LiveOutcomeModeId, LiveOutcomeMode>> = {
  flag: LiveOutcomeMode.FLAG,
  act: LiveOutcomeMode.ACT,
};

function heuristicMessage(heuristic: LiveHeuristicValue) {
  return { action: WIRE_RULE_ACTIONS[heuristic.action], threshold: heuristic.threshold, windowSeconds: heuristic.windowSeconds };
}

export function rulesMessage(rules: LiveRulesValue) {
  return {
    termLists: rules.termLists.map((list) => ({
      id: list.id,
      matchMode: WIRE_MATCH_MODES[list.matchMode],
      action: WIRE_RULE_ACTIONS[list.action],
      terms: list.terms,
      ...(list.outcomeTarget === null ? {} : { outcomeTarget: list.outcomeTarget }),
    })),
    allowTerms: rules.allowTerms,
    regexRules: rules.regexRules.map((rule) => ({
      id: rule.id,
      pattern: rule.pattern,
      action: WIRE_RULE_ACTIONS[rule.action],
      ...(rule.outcomeTarget === null ? {} : { outcomeTarget: rule.outcomeTarget }),
    })),
    heuristics: {
      messageRate: heuristicMessage(rules.heuristics.messageRate),
      repetition: heuristicMessage(rules.heuristics.repetition),
      similarity: heuristicMessage(rules.heuristics.similarity),
      caps: heuristicMessage(rules.heuristics.caps),
      links: heuristicMessage(rules.heuristics.links),
      ipAddresses: heuristicMessage(rules.heuristics.ipAddresses),
      newAccounts: heuristicMessage(rules.heuristics.newAccounts),
      linkAllowlist: rules.linkAllowlist,
    },
  };
}

function policyFields({ escalation, outcomes, raid, rules, screen }: LivePolicyValue) {
  return {
    rules: rulesMessage(rules),
    screen: { thresholds: screen.thresholds, windowSeconds: screen.windowSeconds },
    escalation: {
      enabled: escalation.enabled,
      limits: { ...escalation.limits, tokensPerDay: BigInt(escalation.limits.tokensPerDay) },
      contextLines: escalation.contextLines,
      contextSeconds: escalation.contextSeconds,
    },
    outcomes: {
      rules: outcomes.rules.map((rule) => ({
        outcomeTarget: rule.outcomeTarget,
        mode: WIRE_OUTCOME_MODES[rule.mode],
        ...(rule.mode === 'act' && rule.maxMinutes !== null ? { maxMinutes: rule.maxMinutes } : {}),
      })),
      alerts: [
        { kind: LiveAlertKind.SELF_HARM, enabled: outcomes.alerts.selfHarm },
        { kind: LiveAlertKind.THREATS, enabled: outcomes.alerts.threats },
      ],
      automodTicketsPerDay: outcomes.automodTicketsPerDay,
      automodWebhook: outcomes.automodWebhook,
      ...(outcomes.ticketWithoutEscalation === null ? {} : { ticketWithoutEscalation: outcomes.ticketWithoutEscalation }),
    },
    raid: {
      flaggedSharePercent: raid.flaggedSharePercent,
      flaggedFloorPlayers: raid.flaggedFloorPlayers,
      flaggedWindowSeconds: raid.flaggedWindowSeconds,
      repeatMinCharacters: raid.repeatMinCharacters,
      repeatPlayers: raid.repeatPlayers,
      repeatWindowSeconds: raid.repeatWindowSeconds,
    },
  };
}

function dataFlowFields({ acknowledgeLiveTranscription, dataFlow }: LiveModerationValue, requirements: AcknowledgementRequirements) {
  return {
    chatMode: WIRE_CHAT_MODES[dataFlow.chatMode],
    voiceMode: WIRE_VOICE_MODES[dataFlow.voiceMode],
    voice: { scope: WIRE_VOICE_SCOPES[dataFlow.voice.scope], watched: dataFlow.voice.watched },
    acknowledgements: acknowledgeLiveTranscription ? acknowledgementInputs([acknowledgementRequest(requirements, 'liveTranscription')]) : [],
  };
}

export function liveSaveChangesDataFlow({ value: stored, voice }: VersionedLiveModeration, next: LiveModerationValue): boolean {
  return (next.acknowledgeLiveTranscription && !voice.acknowledged) || !sameValue(next.dataFlow, stored.dataFlow);
}

export function liveSaveRequest(base: VersionedLiveModeration, value: LiveModerationValue): UpdateLiveModerationSettingsRequest {
  return create(UpdateLiveModerationSettingsRequestSchema, {
    expectedVersion: BigInt(base.version),
    ...policyFields(value.policy),
    ...(liveSaveChangesDataFlow(base, value) ? dataFlowFields(value, base.voice.requirements) : {}),
  });
}
