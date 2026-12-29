import type { AiConnectionInfo, AiProvider, AiResolvedScopeId } from '@/features/settings/moderation/ai-connection/ai';
import { holdsAcknowledgement } from '@/features/settings/moderation/acknowledgements';
import type {
  ScreeningConnectionInput,
  ScreeningKindId,
  ScreeningLimitsValue,
  ScreeningSettingsState,
} from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { ScreeningLimitsSchema } from '@proto/modl/v1/screening_pb.ts';
import { canSave, hasUsableKey, normalizedBaseUrl, type AiDraft, type AiDraftEdits } from '../../ai-connection/ai-connection.ts';
import { isPrivateHost } from '@/lib/host-scope.ts';
import { inclusiveRangeOf } from '@/api/proto-bounds.ts';
import type { WholeNumberRange } from '@/lib/whole-number.ts';

export type ScreeningProviderKind = Exclude<ScreeningKindId, 'none'>;

export const SCREENING_PROVIDER_KINDS: readonly ScreeningProviderKind[] = ['moderationApi', 'guardModel'];

export const SCREENING_LIMIT_BOUNDS: Readonly<Record<keyof ScreeningLimitsValue, WholeNumberRange>> = {
  linesPerDay: inclusiveRangeOf(ScreeningLimitsSchema.field.linesPerDay),
  tokensPerDay: inclusiveRangeOf(ScreeningLimitsSchema.field.tokensPerDay),
  concurrentCalls: inclusiveRangeOf(ScreeningLimitsSchema.field.concurrentCalls),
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

export interface ScreeningAddress {
  kind: ScreeningKindId;
  baseUrl: string;
  testedScope: AiResolvedScopeId | null;
}

function isSavedAddress({ connection }: ScreeningSettingsState, { kind, baseUrl }: ScreeningAddress): boolean {
  return kind === connection.kind && (kind !== 'guardModel' || normalizedBaseUrl(baseUrl) === normalizedBaseUrl(connection.guardBaseUrl));
}

export function screeningScope(state: ScreeningSettingsState, address: ScreeningAddress): AiResolvedScopeId | null {
  return address.testedScope ?? (isSavedAddress(state, address) ? state.connection.resolvedScope : null);
}

export function guardHostToAcknowledge(state: ScreeningSettingsState, address: ScreeningAddress): string | null {
  const baseUrl = address.baseUrl.trim();
  if (address.kind !== 'guardModel' || !URL.canParse(baseUrl)) return null;
  const host = new URL(baseUrl).hostname;
  const scope = screeningScope(state, address);
  const local = scope === null ? !isSavedAddress(state, address) && isPrivateHost(host) : scope === 'local';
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
