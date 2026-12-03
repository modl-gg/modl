import { COMMENT_ACTION, REOPEN_ACTION } from './quick-actions.ts';

export type TicketSenderType = 'user' | 'staff' | 'system';

const NON_CLOSING_ACTIONS: ReadonlySet<string> = new Set(['', COMMENT_ACTION, REOPEN_ACTION]);

export function senderTypeOfReplyType(type: string): TicketSenderType {
  if (type === 'staff') return 'staff';
  if (type === 'system') return 'system';
  return 'user';
}

export function closingActionOf(action: string): string | undefined {
  return NON_CLOSING_ACTIONS.has(action) ? undefined : action;
}
