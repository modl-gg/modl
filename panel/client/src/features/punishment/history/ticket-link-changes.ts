export interface TicketLinkChanges {
  readonly added: readonly string[];
  readonly removed: readonly string[];
}

export const NO_TICKET_LINK_CHANGES: TicketLinkChanges = { added: [], removed: [] };

function including(ids: readonly string[], id: string): readonly string[] {
  return ids.includes(id) ? ids : [...ids, id];
}

function excluding(ids: readonly string[], id: string): readonly string[] {
  return ids.filter((candidate) => candidate !== id);
}

export function withTicketAttached(changes: TicketLinkChanges, ticketId: string): TicketLinkChanges {
  return changes.removed.includes(ticketId)
    ? { added: changes.added, removed: excluding(changes.removed, ticketId) }
    : { added: including(changes.added, ticketId), removed: changes.removed };
}

export function withTicketDetached(changes: TicketLinkChanges, ticketId: string): TicketLinkChanges {
  return changes.added.includes(ticketId)
    ? { added: excluding(changes.added, ticketId), removed: changes.removed }
    : { added: changes.added, removed: including(changes.removed, ticketId) };
}

export function linkedTicketIds(attached: readonly string[], changes: TicketLinkChanges): string[] {
  const kept = attached.filter((id) => !changes.removed.includes(id));
  return [...new Set([...kept, ...changes.added])];
}
