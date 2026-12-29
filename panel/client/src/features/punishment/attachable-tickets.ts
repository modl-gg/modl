export interface TicketSummary {
  readonly id?: string | undefined;
  readonly subject?: string | undefined;
  readonly type?: string | undefined;
  readonly reportedPlayerUuid?: string | undefined;
  readonly locked: boolean;
}

export interface AttachableTicket {
  readonly id: string;
  readonly subject: string;
  readonly type: string;
}

export function isAttachableReport<Ticket extends TicketSummary>(
  ticket: Ticket,
  playerId: string,
): ticket is Ticket & { readonly id: string } {
  return ticket.id !== undefined && ticket.reportedPlayerUuid === playerId && !ticket.locked;
}

export function attachableTickets(tickets: readonly TicketSummary[], playerId: string): AttachableTicket[] {
  return tickets.flatMap((ticket) => isAttachableReport(ticket, playerId)
    ? [{ id: ticket.id, subject: ticket.subject ?? '', type: ticket.type ?? '' }]
    : []);
}
