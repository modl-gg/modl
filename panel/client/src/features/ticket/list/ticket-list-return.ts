const TICKET_LIST_MARKER = 'modlTicketList';

export const OPENED_FROM_TICKET_LIST = { [TICKET_LIST_MARKER]: true } as const;

export function openedFromTicketList(state: unknown): boolean {
  return typeof state === 'object' && state !== null && TICKET_LIST_MARKER in state;
}
