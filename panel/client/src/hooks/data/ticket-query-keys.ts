export const PANEL_TICKETS_PATH = '/v1/panel/tickets';
export const PANEL_TICKETS_QUERY_ROOT = [PANEL_TICKETS_PATH] as const;

export const TICKET_COUNTS_PATH = `${PANEL_TICKETS_PATH}/counts`;
export const TICKET_COUNTS_QUERY_ROOT = [TICKET_COUNTS_PATH] as const;

const SUBSCRIBED_TICKET_UPDATES_PATH = '/v1/panel/ticket-subscriptions/updates';
const ASSIGNED_TICKET_UPDATES_PATH = '/v1/panel/ticket-subscriptions/assigned-updates';

export const TICKET_UPDATES_QUERY_ROOTS = [
  [SUBSCRIBED_TICKET_UPDATES_PATH],
  [ASSIGNED_TICKET_UPDATES_PATH],
] as const;

export function subscribedTicketUpdatesQueryKey(limit: number) {
  return [SUBSCRIBED_TICKET_UPDATES_PATH, limit] as const;
}

export function assignedTicketUpdatesQueryKey(limit: number) {
  return [ASSIGNED_TICKET_UPDATES_PATH, limit] as const;
}

type TicketQueryFilters = Readonly<Record<string, unknown>>;

export function ticketListQueryKey(filters: TicketQueryFilters) {
  return [PANEL_TICKETS_PATH, filters] as const;
}

export function ticketCountsQueryKey(filters: TicketQueryFilters) {
  return [TICKET_COUNTS_PATH, filters] as const;
}

export function panelTicketQueryKey(id: string) {
  return [PANEL_TICKETS_PATH, id] as const;
}

export function playerTicketsQueryKey(uuid: string) {
  return [PANEL_TICKETS_PATH, 'player', uuid] as const;
}
