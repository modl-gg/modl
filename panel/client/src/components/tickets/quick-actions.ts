import type { QuickResponseAction, QuickResponseSettings } from '@proto/modl/v1/settings_pb.ts';
import { ticketCategoryOfName, type TicketCategory } from '../../lib/ticket-categories.ts';

export type AppealDecision = 'pardon' | 'reduce' | 'reject';

export const COMMENT_ACTION = 'Comment';
export const CLOSE_ACTION = 'Close';
export const REOPEN_ACTION = 'Reopen';

const REPORTED_PLAYER_PLACEHOLDER = '{reported-player}';

const APPEAL_DECISIONS: ReadonlyMap<string, AppealDecision> = new Map([
  ['pardon', 'pardon'],
  ['reduce', 'reduce'],
  ['reject', 'reject'],
]);

export function appealDecisionOf(action: QuickResponseAction | undefined): AppealDecision | undefined {
  return action === undefined ? undefined : APPEAL_DECISIONS.get(action.appealAction);
}

export function quickActionsFor(
  settings: QuickResponseSettings | null | undefined,
  category: TicketCategory,
  showsDecision: (decision: AppealDecision) => boolean,
  mayClose: boolean,
): QuickResponseAction[] {
  return (settings?.categories ?? [])
    .filter((quickCategory) => quickCategory.ticketTypes.some((type) => ticketCategoryOfName(type) === category))
    .sort((a, b) => (a.order ?? 0) - (b.order ?? 0))
    .flatMap((quickCategory) => quickCategory.actions)
    .filter((action) => {
      const decision = appealDecisionOf(action);
      return decision === undefined ? mayClose || action.closeTicket !== true : showsDecision(decision);
    });
}

export function isReduceAction(action: QuickResponseAction | undefined): boolean {
  return appealDecisionOf(action) === 'reduce';
}

export function fillQuickResponseMessage(message: string, reportedPlayer: string): string {
  return reportedPlayer ? message.replaceAll(REPORTED_PLAYER_PLACEHOLDER, reportedPlayer) : message;
}
