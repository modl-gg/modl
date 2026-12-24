import { create } from '@bufbuild/protobuf';
import { queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  LiveChatMode,
  LiveMatchMode,
  LiveRuleAction,
  LiveVoiceMode,
  LiveVoiceScope,
  WatchPlayerRequestSchema,
  type LiveHeuristic,
  type LiveHeuristics,
  type LiveRules,
} from '@proto/modl/v1/live_moderation_pb.ts';
import {
  LiveAlertKind,
  LiveBreakerState,
  LiveLadderState,
  LiveLane,
  LiveModerationHealthResponseSchema,
  LiveModerationProjectionResponseSchema,
  LiveModerationSettingsEnvelopeSchema,
  LiveModerationStatsResponseSchema,
  LiveOutcomeMode,
  LiveRuleHitKind,
  LiveRuleTestRequestSchema,
  LiveRuleTestResponseSchema,
  LiveWatchEntrySchema,
  LiveWatchListResponseSchema,
  UpdateLiveModerationSettingsRequestSchema,
  type LiveBounds,
  type LiveHeuristicBounds,
  type LiveHeuristicLimits,
  type LiveLaneHealth,
  type LiveModerationSettingsEnvelope,
  type LiveWatchEntry,
} from '@proto/modl/v1/live_moderation_panel_pb.ts';
import { ScreeningKind } from '@proto/modl/v1/screening_pb.ts';
import {
  AutomodEpisodeDecision,
  AutomodEpisodeSource,
  AutomodEpisodesResponseSchema,
  type AutomodEpisode,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { apiFetch } from '@/lib/api';
import { apiErrorCode } from '@/lib/http-error';
import { protoFetch, protoHttpErrorOf, protoSend } from '@/lib/proto-fetch';
import { toNum, tsToIso } from '@/lib/proto-ui';
import { sameValue } from '@/lib/settings-save-model';
import { steppedSave } from '@/lib/stepped-save';
import {
  acknowledgementInputs,
  acknowledgementRequest,
  holdsAcknowledgement,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequirements,
} from './acknowledgements';
import { useVersionedSettingsSave } from './settings';
import type { QueryGate } from './query-gate';

const LIVE_MODERATION_PATH = '/v1/panel/settings/live-moderation';
const LIVE_WATCH_PATH = '/v1/panel/live-moderation/watch';

export type LiveChatModeId = 'off' | 'measure' | 'observe' | 'act';
export type LiveVoiceModeId = 'off' | 'measure' | 'observe';
export type LiveVoiceScopeId = 'watched' | 'everyone';
export type LiveRuleActionId = 'off' | 'flag' | 'warn' | 'block';
export type LiveMatchModeId = 'wholeWord' | 'anywhere' | 'prefix' | 'suffix';
export type LiveOutcomeModeId = 'flag' | 'act';
export type LiveAlertKindId = 'selfHarm' | 'threats';
export type LiveScreeningKindId = 'none' | 'moderationApi' | 'guardModel';
export type LiveRuleHitKindId = 'term' | 'regex' | 'heuristic';
export type LiveLadderStateId = 'normal' | 'severeOnly' | 'reportsOnly' | 'paused';
export type AutomodDecisionId = 'pending' | 'agreed' | 'disagreed' | 'unreviewed';

export const LIVE_CHAT_MODES: readonly LiveChatModeId[] = ['off', 'measure', 'observe', 'act'];
export const LIVE_VOICE_MODES: readonly LiveVoiceModeId[] = ['off', 'measure', 'observe'];
export const LIVE_VOICE_SCOPES: readonly LiveVoiceScopeId[] = ['watched', 'everyone'];
export const LIVE_RULE_ACTIONS: readonly LiveRuleActionId[] = ['off', 'flag', 'warn', 'block'];
export const LIVE_MATCH_MODES: readonly LiveMatchModeId[] = ['wholeWord', 'anywhere', 'prefix', 'suffix'];
export const LIVE_ALERT_KINDS: readonly LiveAlertKindId[] = ['selfHarm', 'threats'];
export const LIVE_HEURISTIC_IDS = ['messageRate', 'repetition', 'similarity', 'caps', 'links', 'ipAddresses', 'newAccounts'] as const;
export const LIVE_WATCHED_CRITERIA = ['staffList', 'liveTextFlags', 'repeatedReports', 'recentMutes', 'newAccounts'] as const;

export type LiveHeuristicId = (typeof LIVE_HEURISTIC_IDS)[number];
export type LiveWatchedCriterionId = (typeof LIVE_WATCHED_CRITERIA)[number];

const CHAT_MODES: Record<LiveChatMode, LiveChatModeId> = {
  [LiveChatMode.UNSPECIFIED]: 'off',
  [LiveChatMode.OFF]: 'off',
  [LiveChatMode.MEASURE]: 'measure',
  [LiveChatMode.OBSERVE]: 'observe',
  [LiveChatMode.ACT]: 'act',
};
const CHAT_MODE_PROTO: Record<LiveChatModeId, LiveChatMode> = {
  off: LiveChatMode.OFF,
  measure: LiveChatMode.MEASURE,
  observe: LiveChatMode.OBSERVE,
  act: LiveChatMode.ACT,
};
const VOICE_MODES: Record<LiveVoiceMode, LiveVoiceModeId> = {
  [LiveVoiceMode.UNSPECIFIED]: 'off',
  [LiveVoiceMode.OFF]: 'off',
  [LiveVoiceMode.MEASURE]: 'measure',
  [LiveVoiceMode.OBSERVE]: 'observe',
};
const VOICE_MODE_PROTO: Record<LiveVoiceModeId, LiveVoiceMode> = {
  off: LiveVoiceMode.OFF,
  measure: LiveVoiceMode.MEASURE,
  observe: LiveVoiceMode.OBSERVE,
};
const VOICE_SCOPES: Record<LiveVoiceScope, LiveVoiceScopeId> = {
  [LiveVoiceScope.UNSPECIFIED]: 'watched',
  [LiveVoiceScope.WATCHED]: 'watched',
  [LiveVoiceScope.EVERYONE]: 'everyone',
};
const VOICE_SCOPE_PROTO: Record<LiveVoiceScopeId, LiveVoiceScope> = {
  watched: LiveVoiceScope.WATCHED,
  everyone: LiveVoiceScope.EVERYONE,
};
const RULE_ACTIONS: Record<LiveRuleAction, LiveRuleActionId> = {
  [LiveRuleAction.UNSPECIFIED]: 'off',
  [LiveRuleAction.OFF]: 'off',
  [LiveRuleAction.FLAG]: 'flag',
  [LiveRuleAction.WARN]: 'warn',
  [LiveRuleAction.BLOCK]: 'block',
};
const RULE_ACTION_PROTO: Record<LiveRuleActionId, LiveRuleAction> = {
  off: LiveRuleAction.OFF,
  flag: LiveRuleAction.FLAG,
  warn: LiveRuleAction.WARN,
  block: LiveRuleAction.BLOCK,
};
const MATCH_MODES: Record<LiveMatchMode, LiveMatchModeId> = {
  [LiveMatchMode.UNSPECIFIED]: 'wholeWord',
  [LiveMatchMode.WHOLE_WORD]: 'wholeWord',
  [LiveMatchMode.ANYWHERE]: 'anywhere',
  [LiveMatchMode.PREFIX]: 'prefix',
  [LiveMatchMode.SUFFIX]: 'suffix',
};
const MATCH_MODE_PROTO: Record<LiveMatchModeId, LiveMatchMode> = {
  wholeWord: LiveMatchMode.WHOLE_WORD,
  anywhere: LiveMatchMode.ANYWHERE,
  prefix: LiveMatchMode.PREFIX,
  suffix: LiveMatchMode.SUFFIX,
};
const OUTCOME_MODES: Record<LiveOutcomeMode, LiveOutcomeModeId> = {
  [LiveOutcomeMode.UNSPECIFIED]: 'flag',
  [LiveOutcomeMode.FLAG]: 'flag',
  [LiveOutcomeMode.ACT]: 'act',
};
const OUTCOME_MODE_PROTO: Record<LiveOutcomeModeId, LiveOutcomeMode> = {
  flag: LiveOutcomeMode.FLAG,
  act: LiveOutcomeMode.ACT,
};
const ALERT_KINDS: Record<LiveAlertKind, LiveAlertKindId | null> = {
  [LiveAlertKind.UNSPECIFIED]: null,
  [LiveAlertKind.SELF_HARM]: 'selfHarm',
  [LiveAlertKind.THREATS]: 'threats',
};
const ALERT_KIND_PROTO: Record<LiveAlertKindId, LiveAlertKind> = {
  selfHarm: LiveAlertKind.SELF_HARM,
  threats: LiveAlertKind.THREATS,
};
const SCREENING_KINDS: Record<ScreeningKind, LiveScreeningKindId> = {
  [ScreeningKind.UNSPECIFIED]: 'none',
  [ScreeningKind.NONE]: 'none',
  [ScreeningKind.MODERATION_API]: 'moderationApi',
  [ScreeningKind.GUARD_MODEL]: 'guardModel',
};
const HIT_KINDS: Record<LiveRuleHitKind, LiveRuleHitKindId | null> = {
  [LiveRuleHitKind.UNSPECIFIED]: null,
  [LiveRuleHitKind.TERM]: 'term',
  [LiveRuleHitKind.REGEX]: 'regex',
  [LiveRuleHitKind.HEURISTIC]: 'heuristic',
};
const LADDER_STATES: Record<LiveLadderState, LiveLadderStateId> = {
  [LiveLadderState.UNSPECIFIED]: 'normal',
  [LiveLadderState.NORMAL]: 'normal',
  [LiveLadderState.SEVERE_ONLY]: 'severeOnly',
  [LiveLadderState.REPORTS_ONLY]: 'reportsOnly',
  [LiveLadderState.PAUSED]: 'paused',
};
const EPISODE_DECISIONS: Record<AutomodEpisodeDecision, AutomodDecisionId> = {
  [AutomodEpisodeDecision.UNSPECIFIED]: 'pending',
  [AutomodEpisodeDecision.PENDING]: 'pending',
  [AutomodEpisodeDecision.AGREED]: 'agreed',
  [AutomodEpisodeDecision.DISAGREED]: 'disagreed',
  [AutomodEpisodeDecision.UNREVIEWED]: 'unreviewed',
};

export interface LiveTermListValue {
  id: string;
  matchMode: LiveMatchModeId;
  action: LiveRuleActionId;
  outcomeTarget: string | null;
  terms: string[];
}

export interface LiveRegexRuleValue {
  id: string;
  pattern: string;
  action: LiveRuleActionId;
  outcomeTarget: string | null;
}

export interface LiveHeuristicValue {
  action: LiveRuleActionId;
  threshold: number;
  windowSeconds: number;
}

export interface LiveRulesValue {
  termLists: LiveTermListValue[];
  allowTerms: string[];
  regexRules: LiveRegexRuleValue[];
  heuristics: Record<LiveHeuristicId, LiveHeuristicValue>;
  linkAllowlist: string[];
}

export interface LiveScreenThresholdValue {
  category: string;
  score: number;
}

export interface LiveScreenValue {
  thresholds: LiveScreenThresholdValue[];
  windowSeconds: number;
}

export interface LiveUsageLimitsValue {
  callsPerHour: number;
  callsPerDay: number;
  tokensPerDay: number;
  concurrentCalls: number;
  playerCooldownSeconds: number;
}

export interface LiveEscalationValue {
  enabled: boolean;
  limits: LiveUsageLimitsValue;
  contextLines: number;
  contextSeconds: number;
}

export interface LiveOutcomeRuleValue {
  outcomeTarget: string;
  mode: LiveOutcomeModeId;
  maxMinutes: number | null;
}

export interface LiveOutcomesValue {
  rules: LiveOutcomeRuleValue[];
  alerts: Record<LiveAlertKindId, boolean>;
  automodTicketsPerDay: number;
  ticketWithoutEscalation: number | null;
  automodWebhook: boolean;
}

export interface LiveRaidValue {
  flaggedSharePercent: number;
  flaggedFloorPlayers: number;
  flaggedWindowSeconds: number;
  repeatMinCharacters: number;
  repeatPlayers: number;
  repeatWindowSeconds: number;
}

export interface LiveVoiceValue {
  scope: LiveVoiceScopeId;
  watched: Record<LiveWatchedCriterionId, boolean>;
}

export interface LivePolicyValue {
  rules: LiveRulesValue;
  screen: LiveScreenValue;
  escalation: LiveEscalationValue;
  outcomes: LiveOutcomesValue;
  raid: LiveRaidValue;
}

export interface LiveDataFlowValue {
  chatMode: LiveChatModeId;
  voiceMode: LiveVoiceModeId;
  voice: LiveVoiceValue;
}

export interface LiveModerationValue {
  policy: LivePolicyValue;
  dataFlow: LiveDataFlowValue;
  acknowledgeLiveTranscription: boolean;
}

export interface LiveVoiceReadinessValue {
  transcriptionReady: boolean;
  everyoneAllowed: boolean;
  acknowledged: boolean;
  requirements: AcknowledgementRequirements;
}

export interface VersionedLiveModeration {
  value: LiveModerationValue;
  version: number;
  choiceMade: boolean;
  rulesRevision: string;
  screeningKind: LiveScreeningKindId;
  screeningAcknowledgementMissing: boolean;
  escalationReady: boolean;
  outcomeDefaults: LiveOutcomeDefaultsValue;
  voice: LiveVoiceReadinessValue;
  heuristicLimits: Record<LiveHeuristicId, LiveHeuristicBoundsValue>;
}

export interface LiveBoundsValue {
  min: number;
  max: number;
}

export interface LiveHeuristicBoundsValue {
  threshold: LiveBoundsValue | null;
  windowSeconds: LiveBoundsValue | null;
}

export interface LiveOutcomeDefaultsValue {
  muteMinutes: number;
  ticketWithoutEscalation: number;
}

export interface LiveRuleHitValue {
  kind: LiveRuleHitKindId | null;
  ruleId: string;
  action: LiveRuleActionId;
  outcomeTarget: string | null;
}

export interface LiveRuleTestResult {
  action: LiveRuleActionId;
  hits: LiveRuleHitValue[];
  normalized: string;
}

export interface LiveOutcomeStatsValue {
  outcomeTarget: string;
  decided: number;
  agreed: number;
  lowerBound: number;
  ready: boolean;
  pendingFlags: number;
}

export interface LiveHealthValue {
  screenedShare: number;
  droppedLinesLastHour: number;
  ladder: LiveLadderStateId;
  escalationPausedUntil: string | null;
  automodTicketsToday: number;
  chatLoggingAvailable: boolean;
  transcribedShare: number;
  droppedSegmentsLastHour: number;
  disruptiveMicrophonesLastHour: number;
  voiceWatchedOnly: boolean;
  transcriptionPausedUntil: string | null;
}

export interface LiveProjectionValue {
  escalationsPerDay: number;
  screeningLinesPerDay: number;
  screeningTokensPerDay: number;
  escalationTokensPerDay: number;
  transcriptionMinutesPerDay: number;
  costPerDay: number | null;
  measuredDays: number;
}

export interface LiveWatchEntryValue {
  minecraftUuid: string;
  username: string;
  reason: string;
  addedBy: string;
  expiresAt: string | null;
}

export interface AutomodVoiceQuoteValue {
  clipId: string;
  speakerUuid: string;
  lineKey: string;
}

export interface AutomodEvidenceValue {
  key: string;
  text: string;
  sentAt: string | null;
  serverName: string;
  bySubject: boolean;
  voice: AutomodVoiceQuoteValue | null;
}

export interface AutomodEpisodeValue {
  id: string;
  openedAt: string | null;
  voice: boolean;
  outcomeTarget: string;
  decision: AutomodDecisionId;
  evidence: AutomodEvidenceValue[];
  analysis: string | null;
  suggestedType: number | null;
  decidedBy: string | null;
  punishmentId: string | null;
}

export interface AutomodEpisodesValue {
  episodes: AutomodEpisodeValue[];
  droppedEpisodes: number;
}

const DEFAULT_HEURISTIC: LiveHeuristicValue = { action: 'off', threshold: 0, windowSeconds: 0 };

function heuristicOf(heuristic: LiveHeuristic | undefined): LiveHeuristicValue {
  if (heuristic === undefined) return DEFAULT_HEURISTIC;
  return { action: RULE_ACTIONS[heuristic.action], threshold: heuristic.threshold, windowSeconds: heuristic.windowSeconds };
}

function heuristicsOf(heuristics: LiveHeuristics | undefined): Record<LiveHeuristicId, LiveHeuristicValue> {
  return {
    messageRate: heuristicOf(heuristics?.messageRate),
    repetition: heuristicOf(heuristics?.repetition),
    similarity: heuristicOf(heuristics?.similarity),
    caps: heuristicOf(heuristics?.caps),
    links: heuristicOf(heuristics?.links),
    ipAddresses: heuristicOf(heuristics?.ipAddresses),
    newAccounts: heuristicOf(heuristics?.newAccounts),
  };
}

function rulesOf(rules: LiveRules | undefined): LiveRulesValue {
  return {
    termLists: (rules?.termLists ?? []).map((list) => ({
      id: list.id,
      matchMode: MATCH_MODES[list.matchMode],
      action: RULE_ACTIONS[list.action],
      outcomeTarget: list.outcomeTarget ?? null,
      terms: [...list.terms],
    })),
    allowTerms: [...(rules?.allowTerms ?? [])],
    regexRules: (rules?.regexRules ?? []).map((rule) => ({
      id: rule.id,
      pattern: rule.pattern,
      action: RULE_ACTIONS[rule.action],
      outcomeTarget: rule.outcomeTarget ?? null,
    })),
    heuristics: heuristicsOf(rules?.heuristics),
    linkAllowlist: [...(rules?.heuristics?.linkAllowlist ?? [])],
  };
}

function alertsOf(rules: readonly { kind: LiveAlertKind; enabled: boolean }[]): Record<LiveAlertKindId, boolean> {
  const alerts: Record<LiveAlertKindId, boolean> = { selfHarm: false, threats: false };
  for (const rule of rules) {
    const kind = ALERT_KINDS[rule.kind];
    if (kind !== null) alerts[kind] = rule.enabled;
  }
  return alerts;
}

function boundsOf(bounds: LiveBounds | undefined): LiveBoundsValue | null {
  return bounds === undefined ? null : { min: bounds.min, max: bounds.max };
}

function heuristicBoundsOf(bounds: LiveHeuristicBounds | undefined): LiveHeuristicBoundsValue {
  return { threshold: boundsOf(bounds?.threshold), windowSeconds: boundsOf(bounds?.windowSeconds) };
}

function heuristicLimitsOf(limits: LiveHeuristicLimits | undefined): Record<LiveHeuristicId, LiveHeuristicBoundsValue> {
  return {
    messageRate: heuristicBoundsOf(limits?.messageRate),
    repetition: heuristicBoundsOf(limits?.repetition),
    similarity: heuristicBoundsOf(limits?.similarity),
    caps: heuristicBoundsOf(limits?.caps),
    links: heuristicBoundsOf(limits?.links),
    ipAddresses: heuristicBoundsOf(limits?.ipAddresses),
    newAccounts: heuristicBoundsOf(limits?.newAccounts),
  };
}

function versionedOf(envelope: LiveModerationSettingsEnvelope): VersionedLiveModeration {
  const data = envelope.data;
  const limits = data?.escalation?.limits;
  const raid = data?.raid;
  const watched = data?.voice?.watched;
  const requirements = toRequirements(envelope.acknowledgementRequirements);
  return {
    value: {
      policy: {
        rules: rulesOf(data?.rules),
        screen: {
          thresholds: (data?.screen?.thresholds ?? []).map((threshold) => ({ category: threshold.category, score: threshold.score })),
          windowSeconds: data?.screen?.windowSeconds ?? 10,
        },
        escalation: {
          enabled: data?.escalation?.enabled ?? false,
          limits: {
            callsPerHour: limits?.callsPerHour ?? 1,
            callsPerDay: limits?.callsPerDay ?? 1,
            tokensPerDay: toNum(limits?.tokensPerDay ?? 1n),
            concurrentCalls: limits?.concurrentCalls ?? 1,
            playerCooldownSeconds: limits?.playerCooldownSeconds ?? 0,
          },
          contextLines: data?.escalation?.contextLines ?? 20,
          contextSeconds: data?.escalation?.contextSeconds ?? 120,
        },
        outcomes: {
          rules: (data?.outcomes?.rules ?? []).map((rule) => ({
            outcomeTarget: rule.outcomeTarget,
            mode: OUTCOME_MODES[rule.mode],
            maxMinutes: rule.maxMinutes ?? null,
          })),
          alerts: alertsOf(data?.outcomes?.alerts ?? []),
          automodTicketsPerDay: data?.outcomes?.automodTicketsPerDay ?? 50,
          ticketWithoutEscalation: data?.outcomes?.ticketWithoutEscalation ?? null,
          automodWebhook: data?.outcomes?.automodWebhook ?? false,
        },
        raid: {
          flaggedSharePercent: raid?.flaggedSharePercent ?? 5,
          flaggedFloorPlayers: raid?.flaggedFloorPlayers ?? 5,
          flaggedWindowSeconds: raid?.flaggedWindowSeconds ?? 60,
          repeatMinCharacters: raid?.repeatMinCharacters ?? 12,
          repeatPlayers: raid?.repeatPlayers ?? 3,
          repeatWindowSeconds: raid?.repeatWindowSeconds ?? 30,
        },
      },
      dataFlow: {
        chatMode: CHAT_MODES[data?.chatMode ?? LiveChatMode.OFF],
        voiceMode: VOICE_MODES[data?.voiceMode ?? LiveVoiceMode.OFF],
        voice: {
          scope: VOICE_SCOPES[data?.voice?.scope ?? LiveVoiceScope.WATCHED],
          watched: {
            staffList: watched?.staffList ?? false,
            liveTextFlags: watched?.liveTextFlags ?? false,
            repeatedReports: watched?.repeatedReports ?? false,
            recentMutes: watched?.recentMutes ?? false,
            newAccounts: watched?.newAccounts ?? false,
          },
        },
      },
      acknowledgeLiveTranscription: false,
    },
    version: envelope.meta === undefined ? 0 : toNum(envelope.meta.version),
    choiceMade: envelope.choiceMadeAt !== undefined,
    rulesRevision: envelope.rulesRevision,
    screeningKind: SCREENING_KINDS[envelope.screeningKind],
    screeningAcknowledgementMissing: envelope.screeningAcknowledgementMissing,
    escalationReady: envelope.escalationReady,
    outcomeDefaults: {
      muteMinutes: envelope.outcomeDefaults?.muteMinutes ?? 0,
      ticketWithoutEscalation: envelope.outcomeDefaults?.ticketWithoutEscalation ?? 0,
    },
    voice: {
      transcriptionReady: envelope.voiceTranscriptionReady,
      everyoneAllowed: envelope.voiceEveryoneAllowed,
      acknowledged: holdsAcknowledgement(toAcknowledgements(envelope.acknowledgements), requirements, 'liveTranscription', null),
      requirements,
    },
    heuristicLimits: heuristicLimitsOf(envelope.heuristicLimits),
  };
}

export const NO_HEURISTIC_LIMITS = heuristicLimitsOf(undefined);

export const EMPTY_LIVE_MODERATION: LiveModerationValue = versionedOf(create(LiveModerationSettingsEnvelopeSchema, {})).value;

function heuristicMessage(heuristic: LiveHeuristicValue) {
  return { action: RULE_ACTION_PROTO[heuristic.action], threshold: heuristic.threshold, windowSeconds: heuristic.windowSeconds };
}

export function rulesMessage(rules: LiveRulesValue) {
  return {
    termLists: rules.termLists.map((list) => ({
      id: list.id,
      matchMode: MATCH_MODE_PROTO[list.matchMode],
      action: RULE_ACTION_PROTO[list.action],
      terms: list.terms,
      ...(list.outcomeTarget === null ? {} : { outcomeTarget: list.outcomeTarget }),
    })),
    allowTerms: rules.allowTerms,
    regexRules: rules.regexRules.map((rule) => ({
      id: rule.id,
      pattern: rule.pattern,
      action: RULE_ACTION_PROTO[rule.action],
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

function policyRequest(expectedVersion: number, policy: LivePolicyValue) {
  const { escalation, outcomes, raid, screen } = policy;
  return create(UpdateLiveModerationSettingsRequestSchema, {
    expectedVersion: BigInt(expectedVersion),
    rules: rulesMessage(policy.rules),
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
        mode: OUTCOME_MODE_PROTO[rule.mode],
        ...(rule.mode === 'act' && rule.maxMinutes !== null ? { maxMinutes: rule.maxMinutes } : {}),
      })),
      alerts: LIVE_ALERT_KINDS.map((kind) => ({ kind: ALERT_KIND_PROTO[kind], enabled: outcomes.alerts[kind] })),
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
  });
}

function dataFlowRequest(expectedVersion: number, { acknowledgeLiveTranscription, dataFlow }: LiveModerationValue,
  requirements: AcknowledgementRequirements) {
  return create(UpdateLiveModerationSettingsRequestSchema, {
    expectedVersion: BigInt(expectedVersion),
    chatMode: CHAT_MODE_PROTO[dataFlow.chatMode],
    voiceMode: VOICE_MODE_PROTO[dataFlow.voiceMode],
    voice: { scope: VOICE_SCOPE_PROTO[dataFlow.voice.scope], watched: dataFlow.voice.watched },
    acknowledgements: acknowledgeLiveTranscription ? acknowledgementInputs([acknowledgementRequest(requirements, 'liveTranscription')]) : [],
  });
}

const liveModerationQuery = () => queryOptions({
  queryKey: [LIVE_MODERATION_PATH],
  queryFn: async () => versionedOf(await protoFetch(LiveModerationSettingsEnvelopeSchema, LIVE_MODERATION_PATH)),
  refetchOnWindowFocus: false,
});

export function useLiveModerationSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...liveModerationQuery(), enabled });
}

export interface LiveModerationWrite {
  base: VersionedLiveModeration;
  value: LiveModerationValue;
}

async function putSettings(path: string, request: ReturnType<typeof policyRequest>): Promise<VersionedLiveModeration> {
  return versionedOf(await protoSend('PUT', path, UpdateLiveModerationSettingsRequestSchema, request, LiveModerationSettingsEnvelopeSchema));
}

function putPolicy(stored: VersionedLiveModeration, { policy }: LiveModerationValue): Promise<VersionedLiveModeration> {
  return putSettings(LIVE_MODERATION_PATH, policyRequest(stored.version, policy));
}

function putDataFlow(stored: VersionedLiveModeration, value: LiveModerationValue): Promise<VersionedLiveModeration> {
  return putSettings(`${LIVE_MODERATION_PATH}/data-flow`, dataFlowRequest(stored.version, value, stored.voice.requirements));
}

const saveLiveModeration = steppedSave<VersionedLiveModeration, LiveModerationValue>({
  steps: [
    { needed: (stored, next) => !sameValue(next.policy, stored.value.policy), send: putPolicy },
    { needed: (stored, next) => !sameValue(next.dataFlow, stored.value.dataFlow), send: putDataFlow },
  ],
  confirmUnchanged: putPolicy,
});

export function useSaveLiveModeration() {
  const queryClient = useQueryClient();
  const queryKey = liveModerationQuery().queryKey;
  return useVersionedSettingsSave(queryKey, ({ value }: { expectedVersion: number; value: LiveModerationWrite }) => (
    saveLiveModeration(value.base, value.value, (saved) => {
      queryClient.setQueryData(queryKey, saved);
    })
  ), { cached: (saved) => saved });
}

export type LiveSaveFailureId =
  | 'notReady'
  | 'limitsInvalid'
  | 'rulesInvalid'
  | 'transcriptionMissing'
  | 'transcriptionNotLocal'
  | 'acknowledgementRequired';

const LIVE_SAVE_FAILURES: Readonly<Record<string, LiveSaveFailureId>> = {
  LIVE_OUTCOME_NOT_READY: 'notReady',
  LIVE_LIMITS_INVALID: 'limitsInvalid',
  LIVE_RULE_INVALID: 'rulesInvalid',
  TRANSCRIPTION_NOT_CONFIGURED: 'transcriptionMissing',
  LIVE_VOICE_NOT_LOCAL: 'transcriptionNotLocal',
  ACKNOWLEDGEMENT_REQUIRED: 'acknowledgementRequired',
};

export function liveSaveFailure(error: unknown): LiveSaveFailureId | null {
  const code = apiErrorCode(error);
  return code === null ? null : LIVE_SAVE_FAILURES[code] ?? null;
}

export function useTestLiveRules() {
  return useMutation({
    mutationFn: async ({ text, rules }: { text: string; rules: LiveRulesValue }): Promise<LiveRuleTestResult> => {
      const response = await protoSend('POST', `${LIVE_MODERATION_PATH}/test`, LiveRuleTestRequestSchema,
        create(LiveRuleTestRequestSchema, { text, rules: rulesMessage(rules) }), LiveRuleTestResponseSchema);
      return {
        action: RULE_ACTIONS[response.action],
        normalized: response.normalized,
        hits: response.hits.map((hit) => ({
          kind: HIT_KINDS[hit.kind],
          ruleId: hit.ruleId,
          action: RULE_ACTIONS[hit.action],
          outcomeTarget: hit.outcomeTarget ?? null,
        })),
      };
    },
  });
}

export function useLiveModerationStats({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [LIVE_MODERATION_PATH, 'stats'],
    enabled,
    queryFn: async (): Promise<LiveOutcomeStatsValue[]> => {
      const response = await protoFetch(LiveModerationStatsResponseSchema, `${LIVE_MODERATION_PATH}/stats`);
      return response.outcomes.map((outcome) => ({
        outcomeTarget: outcome.outcomeTarget,
        decided: outcome.decided,
        agreed: outcome.agreed,
        lowerBound: outcome.agreementLowerBound,
        ready: outcome.ready,
        pendingFlags: outcome.pendingFlags,
      }));
    },
    refetchOnWindowFocus: false,
  });
}

function pausedUntil(lanes: readonly LiveLaneHealth[], wanted: LiveLane): string | null {
  return tsToIso(lanes.find((lane) => lane.lane === wanted && lane.breaker === LiveBreakerState.OPEN)?.pausedUntil);
}

export function useLiveModerationHealth({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [LIVE_MODERATION_PATH, 'health'],
    enabled,
    queryFn: async (): Promise<LiveHealthValue> => {
      const response = await protoFetch(LiveModerationHealthResponseSchema, `${LIVE_MODERATION_PATH}/health`);
      return {
        screenedShare: response.screenedShare,
        droppedLinesLastHour: toNum(response.droppedLinesLastHour),
        ladder: LADDER_STATES[response.ladder],
        escalationPausedUntil: pausedUntil(response.lanes, LiveLane.LIVE_ESCALATION),
        automodTicketsToday: response.automodTicketsToday,
        chatLoggingAvailable: response.chatLoggingAvailable,
        transcribedShare: response.transcribedShare,
        droppedSegmentsLastHour: toNum(response.droppedSegmentsLastHour),
        disruptiveMicrophonesLastHour: toNum(response.disruptiveMicrophonesLastHour),
        voiceWatchedOnly: response.voiceWatchedOnly,
        transcriptionPausedUntil: pausedUntil(response.lanes, LiveLane.LIVE_TRANSCRIPTION),
      };
    },
    refetchInterval: 60_000,
    refetchOnWindowFocus: false,
  });
}

export function useLiveModerationProjection({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [LIVE_MODERATION_PATH, 'projection'],
    enabled,
    queryFn: async (): Promise<LiveProjectionValue> => {
      const response = await protoFetch(LiveModerationProjectionResponseSchema, `${LIVE_MODERATION_PATH}/projection`);
      return {
        escalationsPerDay: toNum(response.escalationsPerDay),
        screeningLinesPerDay: toNum(response.screeningLinesPerDay),
        screeningTokensPerDay: toNum(response.screeningTokensPerDay),
        escalationTokensPerDay: toNum(response.escalationTokensPerDay),
        transcriptionMinutesPerDay: toNum(response.transcriptionMinutesPerDay),
        costPerDay: response.costPerDay ?? null,
        measuredDays: response.measuredDays,
      };
    },
    refetchOnWindowFocus: false,
  });
}

function watchEntryOf(entry: LiveWatchEntry): LiveWatchEntryValue {
  return {
    minecraftUuid: entry.minecraftUuid,
    username: entry.username,
    reason: entry.reason,
    addedBy: entry.addedBy,
    expiresAt: tsToIso(entry.expiresAt),
  };
}

const LIVE_WATCH_QUERY_KEY = [LIVE_WATCH_PATH] as const;

async function sendWithoutBody(method: 'POST' | 'DELETE', path: string): Promise<void> {
  const response = await apiFetch(path, { method });
  if (!response.ok) {
    throw await protoHttpErrorOf(response);
  }
}

export function useLiveWatchList({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: LIVE_WATCH_QUERY_KEY,
    enabled,
    queryFn: async () => (await protoFetch(LiveWatchListResponseSchema, LIVE_WATCH_PATH)).entries.map(watchEntryOf),
    refetchOnWindowFocus: false,
  });
}

export function useWatchPlayer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ minecraftUuid, hours, reason }: { minecraftUuid: string; hours: number; reason: string }) => watchEntryOf(await protoSend(
      'POST',
      `${LIVE_WATCH_PATH}/${encodeURIComponent(minecraftUuid)}`,
      WatchPlayerRequestSchema,
      create(WatchPlayerRequestSchema, { hours, reason }),
      LiveWatchEntrySchema,
    )),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: LIVE_WATCH_QUERY_KEY });
    },
  });
}

export function useStopWatchingPlayer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (minecraftUuid: string) => {
      await sendWithoutBody('DELETE', `${LIVE_WATCH_PATH}/${encodeURIComponent(minecraftUuid)}`);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: LIVE_WATCH_QUERY_KEY });
    },
  });
}

const WATCH_FAILURES: Readonly<Record<string, 'limit' | 'full'>> = {
  LIVE_WATCH_LIMIT: 'limit',
  LIVE_WATCH_FULL: 'full',
};

export function watchFailure(error: unknown): 'limit' | 'full' | null {
  const code = apiErrorCode(error);
  return code === null ? null : WATCH_FAILURES[code] ?? null;
}

function evidenceOf(episode: AutomodEpisode): AutomodEvidenceValue[] {
  return episode.evidence.flatMap((evidence, index): AutomodEvidenceValue[] => {
    const source = evidence.source;
    switch (source.case) {
      case 'chat':
        return [{
          key: `chat-${source.value.chatLogId}`,
          text: source.value.text,
          sentAt: tsToIso(source.value.sentAt),
          serverName: source.value.serverName,
          bySubject: source.value.bySubject,
          voice: null,
        }];
      case 'voice':
        return [{
          key: `voice-${source.value.clipId}-${source.value.speakerUuid}-${source.value.lineKey}-${String(index)}`,
          text: '',
          sentAt: null,
          serverName: '',
          bySubject: true,
          voice: { clipId: source.value.clipId, speakerUuid: source.value.speakerUuid, lineKey: source.value.lineKey },
        }];
      case undefined:
        return [];
    }
  });
}

function automodEpisodesPath(ticketId: string): string {
  return `/v1/panel/tickets/${encodeURIComponent(ticketId)}/automod-episodes`;
}

export function useAutomodEpisodes(ticketId: string, { enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [automodEpisodesPath(ticketId)],
    enabled,
    queryFn: async (): Promise<AutomodEpisodesValue> => {
      const response = await protoFetch(AutomodEpisodesResponseSchema, automodEpisodesPath(ticketId));
      return {
        droppedEpisodes: response.droppedEpisodes,
        episodes: response.episodes.map((episode) => ({
          id: episode.id,
          openedAt: tsToIso(episode.openedAt),
          voice: episode.source === AutomodEpisodeSource.VOICE,
          outcomeTarget: episode.outcomeTarget,
          decision: EPISODE_DECISIONS[episode.decision],
          evidence: evidenceOf(episode),
          analysis: episode.verdict?.analysis ?? null,
          suggestedType: episode.verdict?.suggestedAction?.punishmentTypeId ?? null,
          decidedBy: episode.decidedBy ?? null,
          punishmentId: episode.punishmentId ?? null,
        })),
      };
    },
    refetchOnWindowFocus: false,
  });
}

export function useDecideAutomodEpisode(ticketId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ episodeId, decision }: { episodeId: string; decision: 'apply' | 'dismiss' }) => {
      await sendWithoutBody('POST', `${automodEpisodesPath(ticketId)}/${encodeURIComponent(episodeId)}/${decision}`);
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: [automodEpisodesPath(ticketId)] });
    },
  });
}
