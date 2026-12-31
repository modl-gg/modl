export const PANEL_TICKETS_PATH = '/v1/panel/tickets';
export const PANEL_TICKETS_QUERY_ROOT = [PANEL_TICKETS_PATH] as const;

export const ASSIGNED_TICKET_UPDATES_PATH = '/v1/panel/ticket-subscriptions/assigned-updates';

export const TICKET_UPDATES_QUERY_ROOTS = [[ASSIGNED_TICKET_UPDATES_PATH]] as const;

export function assignedTicketUpdatesQueryKey(limit: number) {
  return [ASSIGNED_TICKET_UPDATES_PATH, limit] as const;
}

type TicketQueryFilters = Readonly<Record<string, unknown>>;

export function ticketListQueryKey(filters: TicketQueryFilters) {
  return [PANEL_TICKETS_PATH, filters] as const;
}

export function panelTicketQueryKey(id: string) {
  return [PANEL_TICKETS_PATH, id] as const;
}

export function isPanelTicketQueryKey(queryKey: readonly unknown[], id: string): boolean {
  return queryKey.length === 2 && queryKey[0] === PANEL_TICKETS_PATH && queryKey[1] === id;
}

export function automodEpisodesQueryKey(ticketId: string) {
  return [...panelTicketQueryKey(ticketId), 'automod-episodes'] as const;
}

export const ASSIGNABLE_STAFF_PATH = `${PANEL_TICKETS_PATH}/assignable-staff`;
export const ASSIGNABLE_STAFF_QUERY_KEY = [ASSIGNABLE_STAFF_PATH] as const;

export function ticketsMediaQueryKey(ticketIds: readonly string[]) {
  return [PANEL_TICKETS_PATH, 'media', ticketIds] as const;
}

export function playerTicketsQueryKey(uuid: string) {
  return [PANEL_TICKETS_PATH, 'player', uuid] as const;
}
