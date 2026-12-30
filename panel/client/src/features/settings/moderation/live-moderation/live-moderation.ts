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
import { apiErrorCode } from '@/api/http-error';
import { liveSaveChangesDataFlow, liveSaveRequest, rulesMessage } from '@/features/settings/moderation/live-moderation/live-moderation-save';
import { protoFetch, protoSend, sendWithoutBody } from '@/api/proto-fetch';
import { toNum, tsToIso } from '@/api/proto-ui';
import {
  holdsAcknowledgement,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequirements,
} from '../acknowledgements';
import { CHAT_MODES, SCREENING_KINDS, VOICE_MODES } from './live-moderation-modes';
import type { QueryGate } from '@/api/query-gate';
import type { ScreeningKindId } from './screening/screening-settings';
import { settingsVersion } from '../../save/settings-envelope';
import { useVersionedSettingsSave } from '../../save/versioned-settings';

export const LIVE_MODERATION_PATH = '/v1/panel/settings/live-moderation';
const LIVE_MODERATION_DATA_FLOW_PATH = `${LIVE_MODERATION_PATH}/data-flow`;
const LIVE_WATCH_PATH = '/v1/panel/live-moderation/watch';

export type LiveChatModeId = 'off' | 'measure' | 'observe' | 'act';
export type LiveVoiceModeId = 'off' | 'measure' | 'observe';
export type LiveVoiceScopeId = 'watched' | 'everyone';
export type LiveRuleActionId = 'off' | 'flag' | 'warn' | 'block';
export type LiveMatchModeId = 'wholeWord' | 'anywhere' | 'prefix' | 'suffix';
export type LiveOutcomeModeId = 'flag' | 'act';
export type LiveAlertKindId = 'selfHarm' | 'threats';
export type LiveRuleHitKindId = 'term' | 'regex' | 'heuristic';
export type LiveLadderStateId = 'normal' | 'severeOnly' | 'reportsOnly' | 'paused';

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

const VOICE_SCOPES: Record<LiveVoiceScope, LiveVoiceScopeId> = {
  [LiveVoiceScope.UNSPECIFIED]: 'watched',
  [LiveVoiceScope.WATCHED]: 'watched',
  [LiveVoiceScope.EVERYONE]: 'everyone',
};
const RULE_ACTIONS: Record<LiveRuleAction, LiveRuleActionId> = {
  [LiveRuleAction.UNSPECIFIED]: 'off',
  [LiveRuleAction.OFF]: 'off',
  [LiveRuleAction.FLAG]: 'flag',
  [LiveRuleAction.WARN]: 'warn',
  [LiveRuleAction.BLOCK]: 'block',
};
const MATCH_MODES: Record<LiveMatchMode, LiveMatchModeId> = {
  [LiveMatchMode.UNSPECIFIED]: 'wholeWord',
  [LiveMatchMode.WHOLE_WORD]: 'wholeWord',
  [LiveMatchMode.ANYWHERE]: 'anywhere',
  [LiveMatchMode.PREFIX]: 'prefix',
  [LiveMatchMode.SUFFIX]: 'suffix',
};
const OUTCOME_MODES: Record<LiveOutcomeMode, LiveOutcomeModeId> = {
  [LiveOutcomeMode.UNSPECIFIED]: 'flag',
  [LiveOutcomeMode.FLAG]: 'flag',
  [LiveOutcomeMode.ACT]: 'act',
};
const ALERT_KINDS: Record<LiveAlertKind, LiveAlertKindId | null> = {
  [LiveAlertKind.UNSPECIFIED]: null,
  [LiveAlertKind.SELF_HARM]: 'selfHarm',
  [LiveAlertKind.THREATS]: 'threats',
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
  screeningKind: ScreeningKindId;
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

export function canonicalOutcomeRules(rules: readonly LiveOutcomeRuleValue[]): LiveOutcomeRuleValue[] {
  return rules
    .filter((rule) => rule.mode === 'act')
    .sort((left, right) => left.outcomeTarget.localeCompare(right.outcomeTarget));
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
          rules: canonicalOutcomeRules((data?.outcomes?.rules ?? []).map((rule) => ({
            outcomeTarget: rule.outcomeTarget,
            mode: OUTCOME_MODES[rule.mode],
            maxMinutes: rule.maxMinutes ?? null,
          }))),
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
    version: settingsVersion(envelope.meta),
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

const liveModerationQuery = queryOptions({
  queryKey: [LIVE_MODERATION_PATH],
  queryFn: async () => versionedOf(await protoFetch(LiveModerationSettingsEnvelopeSchema, LIVE_MODERATION_PATH)),
  refetchOnWindowFocus: false,
});

export function useLiveModerationSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...liveModerationQuery, enabled });
}

export interface LiveModerationWrite {
  base: VersionedLiveModeration;
  value: LiveModerationValue;
}

export function useSaveLiveModeration() {
  return useVersionedSettingsSave(liveModerationQuery.queryKey, async ({ base, value }: LiveModerationWrite) => versionedOf(await protoSend(
    'PUT',
    liveSaveChangesDataFlow(base, value) ? LIVE_MODERATION_DATA_FLOW_PATH : LIVE_MODERATION_PATH,
    UpdateLiveModerationSettingsRequestSchema,
    liveSaveRequest(base, value),
    LiveModerationSettingsEnvelopeSchema,
  )), [LIVE_WATCH_QUERY_KEY]);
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

export interface LiveWatchList {
  readonly entries: readonly LiveWatchEntryValue[];
  readonly voiceActive: boolean;
}

const LIVE_WATCH_QUERY_KEY = [LIVE_WATCH_PATH] as const;

export function useLiveWatchList({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: LIVE_WATCH_QUERY_KEY,
    enabled,
    queryFn: async (): Promise<LiveWatchList> => {
      const { entries, voiceActive } = await protoFetch(LiveWatchListResponseSchema, LIVE_WATCH_PATH);
      return { entries: entries.map(watchEntryOf), voiceActive };
    },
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
