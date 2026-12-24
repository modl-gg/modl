import type { AiConnectionInfo, AiProvider, AiResolvedScopeId } from '@/hooks/data/ai';
import { holdsAcknowledgement } from '@/hooks/data/acknowledgements';
import type {
  ScreeningConnectionInput,
  ScreeningKindId,
  ScreeningLimitsValue,
  ScreeningSettingsState,
} from '@/hooks/data/screening-settings';
import { canSave, hasUsableKey, type AiDraft, type AiDraftEdits } from './ai-connection.ts';
import { isPrivateHost } from './host-scope.ts';
import type { WholeNumberRange } from './whole-number.ts';

export type ScreeningProviderKind = Exclude<ScreeningKindId, 'none'>;

export const SCREENING_PROVIDER_KINDS: readonly ScreeningProviderKind[] = ['moderationApi', 'guardModel'];

export const SCREENING_LIMIT_BOUNDS: Readonly<Record<keyof ScreeningLimitsValue, WholeNumberRange>> = {
  linesPerDay: { min: 1, max: 100_000_000 },
  tokensPerDay: { min: 1, max: 1_000_000_000 },
  concurrentCalls: { min: 1, max: 16 },
};

export const SCREENING_PROVIDER_IDS: Readonly<Record<ScreeningProviderKind, string>> = {
  moderationApi: 'moderation-api',
  guardModel: 'guard-model',
};

export function screeningKindOf(providerId: string): ScreeningKindId {
  return SCREENING_PROVIDER_KINDS.find((kind) => SCREENING_PROVIDER_IDS[kind] === providerId) ?? 'none';
}

export function screeningProvider(kind: ScreeningProviderKind, displayName: string): AiProvider {
  const id = SCREENING_PROVIDER_IDS[kind];
  switch (kind) {
    case 'moderationApi':
      return { id, displayName, group: 'cloud', endpoints: [], baseUrlEditable: false, apiKeyRequired: true, keyPageUrl: null };
    case 'guardModel':
      return { id, displayName, group: 'custom', endpoints: [], baseUrlEditable: true, apiKeyRequired: false, keyPageUrl: null };
  }
}

function savedInfo(state: ScreeningSettingsState, kind: ScreeningProviderKind, baseUrl: string, hasApiKey: boolean,
  model: string | null): AiConnectionInfo {
  const active = state.connection.kind === kind;
  return {
    provider: SCREENING_PROVIDER_IDS[kind],
    baseUrl,
    hasApiKey,
    model,
    outputMode: null,
    verifiedAt: active ? state.connection.verifiedAt : null,
    liveModel: null,
    prices: null,
    livePrices: null,
    resolvedScope: active ? state.connection.resolvedScope : null,
  };
}

export function screeningConnections(state: ScreeningSettingsState): AiConnectionInfo[] {
  const { connection } = state;
  const saved: AiConnectionInfo[] = [];
  if (connection.hasModerationApiKey || connection.kind === 'moderationApi') {
    saved.push(savedInfo(state, 'moderationApi', '', connection.hasModerationApiKey, null));
  }
  if (connection.guardBaseUrl !== '' || connection.kind === 'guardModel') {
    saved.push(savedInfo(state, 'guardModel', connection.guardBaseUrl, connection.hasGuardKey, connection.guardModel));
  }
  return saved;
}

export function screeningDraftComplete(kind: ScreeningKindId, draft: AiDraft | null): boolean {
  switch (kind) {
    case 'none':
      return true;
    case 'moderationApi':
      return draft !== null && hasUsableKey(draft);
    case 'guardModel':
      return draft !== null && canSave(draft);
  }
}

export interface GuardAddress {
  kind: ScreeningKindId;
  baseUrl: string;
  resolvedScope: AiResolvedScopeId | null;
}

export function guardHostToAcknowledge(state: ScreeningSettingsState, { kind, baseUrl, resolvedScope }: GuardAddress): string | null {
  const address = baseUrl.trim();
  if (kind !== 'guardModel' || !URL.canParse(address)) return null;
  const host = new URL(address).hostname;
  const local = resolvedScope === null ? isPrivateHost(host) : resolvedScope === 'local';
  return local || holdsAcknowledgement(state.acknowledgements, state.acknowledgementRequirements, 'publicScreening', host) ? null : host;
}

function typedKey(draft: AiDraft, edits: AiDraftEdits | null): string | undefined {
  const typed = draft.apiKey.trim();
  if (typed !== '') return typed;
  return edits?.clearKey === true ? '' : undefined;
}

export function screeningInput(kind: ScreeningKindId, draft: AiDraft | null, edits: AiDraftEdits | null): ScreeningConnectionInput {
  if (kind === 'none' || draft === null) return { kind: 'none' };
  const key = typedKey(draft, edits);
  switch (kind) {
    case 'moderationApi':
      return key === undefined ? { kind } : { kind, moderationApiKey: key };
    case 'guardModel': {
      const input: ScreeningConnectionInput = { kind };
      if (edits?.baseUrl !== undefined) input.guardBaseUrl = draft.baseUrl.trim();
      if (key !== undefined) input.guardKey = key;
      if (edits?.model !== undefined) input.guardModel = draft.model.trim();
      return input;
    }
  }
}
