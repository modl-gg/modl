import type { QuickResponseAction, QuickResponseSettings } from '@proto/modl/v1/settings_pb.ts';
import type { AppealDecision } from '@/features/punishment/punishment-actions.ts';
import { isReportCategory, ticketCategoryOfName, type TicketCategory } from '../ticket-categories.ts';
import { keyByContent } from '@/lib/stable-keys.ts';

export const COMMENT_ACTION = 'Comment';
export const CLOSE_ACTION = 'Close';
export const REOPEN_ACTION = 'Reopen';

const QUICK_CHOICE_PREFIX = 'quick:';
const REPORTED_PLAYER_PLACEHOLDER = '{reported-player}';

const APPEAL_DECISIONS: ReadonlyMap<string, AppealDecision> = new Map([
  ['pardon', 'pardon'],
  ['reduce', 'reduce'],
  ['reject', 'reject'],
]);

export interface QuickActionEntry {
  readonly key: string;
  readonly action: QuickResponseAction;
}

export type ReplyChoice =
  | { readonly kind: 'comment' }
  | { readonly kind: 'close' }
  | { readonly kind: 'quick'; readonly key: string };

export type ResolvedChoice =
  | { readonly kind: 'comment' }
  | { readonly kind: 'close' }
  | { readonly kind: 'quick'; readonly action: QuickResponseAction };

export function appealDecisionOf(action: QuickResponseAction | undefined): AppealDecision | undefined {
  return action === undefined ? undefined : APPEAL_DECISIONS.get(action.appealAction);
}

export function quickActionsFor(
  settings: QuickResponseSettings | null | undefined,
  category: TicketCategory,
  showsDecision: (decision: AppealDecision) => boolean,
  mayClose: boolean,
): QuickActionEntry[] {
  const categoryActions = (settings?.categories ?? [])
    .filter((quickCategory) => quickCategory.ticketTypes.some((type) => ticketCategoryOfName(type) === category))
    .sort((a, b) => (a.order ?? 0) - (b.order ?? 0))
    .flatMap((quickCategory) => quickCategory.actions.map((action) => ({ categoryId: quickCategory.id, action })));

  return keyByContent(categoryActions, ({ categoryId, action }) => `${categoryId}|${action.id}`)
    .map(({ key, item }) => ({ key, action: item.action }))
    .filter(({ action }) => {
      const decision = appealDecisionOf(action);
      return decision === undefined ? mayClose || action.closeTicket !== true : showsDecision(decision);
    });
}

export function offersPunishment(entries: readonly QuickActionEntry[], category: TicketCategory): boolean {
  return isReportCategory(category) && entries.some(({ action }) => action.showPunishment === true);
}

export function choiceValue(choice: ReplyChoice): string {
  return choice.kind === 'quick' ? `${QUICK_CHOICE_PREFIX}${choice.key}` : choice.kind;
}

export function choiceOfValue(value: string): ReplyChoice {
  if (value.startsWith(QUICK_CHOICE_PREFIX)) return { kind: 'quick', key: value.slice(QUICK_CHOICE_PREFIX.length) };
  return { kind: value === 'close' ? 'close' : 'comment' };
}

export function resolveChoice(choice: ReplyChoice, entries: readonly QuickActionEntry[]): ResolvedChoice {
  if (choice.kind !== 'quick') return choice;
  const entry = entries.find(({ key }) => key === choice.key);
  return entry === undefined ? { kind: 'comment' } : { kind: 'quick', action: entry.action };
}

export function quickActionOf(choice: ResolvedChoice): QuickResponseAction | undefined {
  return choice.kind === 'quick' ? choice.action : undefined;
}

export function replyActionLabel(choice: ResolvedChoice): string {
  switch (choice.kind) {
    case 'comment':
      return COMMENT_ACTION;
    case 'close':
      return CLOSE_ACTION;
    case 'quick':
      return choice.action.name;
  }
}

export function closesTicket(choice: ResolvedChoice): boolean {
  return choice.kind === 'close' || quickActionOf(choice)?.closeTicket === true;
}

interface ChoiceDraft {
  readonly text: string;
  readonly template: string;
  readonly choice: ReplyChoice;
}

export function draftWithChoice<Draft extends ChoiceDraft>(draft: Draft, choice: ReplyChoice, template: string): Draft {
  const typed = draft.text.trim() !== '' && draft.text !== draft.template;
  return typed ? { ...draft, choice } : { ...draft, choice, text: template, template };
}

export function isReduceAction(action: QuickResponseAction | undefined): boolean {
  return appealDecisionOf(action) === 'reduce';
}

export function fillQuickResponseMessage(message: string, reportedPlayer: string): string {
  return reportedPlayer ? message.replaceAll(REPORTED_PLAYER_PLACEHOLDER, reportedPlayer) : message;
}
