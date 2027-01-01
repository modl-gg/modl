import { isMediaKindId } from '@/features/media/media-kind.ts';
import { FILTER_VALUES_MAX, SEARCH_TEXT_MAX_LENGTH } from '../ticket-limits.ts';
import { TICKET_CATEGORIES } from '../ticket-categories.ts';
import { DEFAULT_TICKET_LIST_FILTERS, TICKET_SORTS, type TicketListFilters } from './ticket-list-filters.ts';

const PARAMETERS = {
  page: 'page',
  search: 'q',
  status: 'status',
  types: 'type',
  labels: 'label',
  assignees: 'assignee',
  media: 'media',
  automod: 'source',
  sort: 'sort',
} as const satisfies Record<Exclude<keyof TicketListFilters, 'limit'>, string>;

const AUTOMOD_SOURCE = 'automod';
const PAGE_NUMBER = /^[1-9]\d{0,8}$/;
const STATUSES: readonly string[] = ['open', 'closed'];
const SORTS: readonly string[] = TICKET_SORTS;
const TYPES: readonly string[] = TICKET_CATEGORIES;

function knownOr(value: string | null, known: readonly string[], fallback: string): string {
  return value !== null && known.includes(value) ? value : fallback;
}

function distinctValues(params: URLSearchParams, name: string): string[] {
  return [...new Set(params.getAll(name).filter((value) => value !== ''))].slice(0, FILTER_VALUES_MAX);
}

export function parseTicketListSearch(search: string): Required<TicketListFilters> {
  const params = new URLSearchParams(search);
  const page = params.get(PARAMETERS.page) ?? '';
  return {
    page: PAGE_NUMBER.test(page) ? Number(page) : DEFAULT_TICKET_LIST_FILTERS.page,
    limit: DEFAULT_TICKET_LIST_FILTERS.limit,
    search: (params.get(PARAMETERS.search) ?? DEFAULT_TICKET_LIST_FILTERS.search).slice(0, SEARCH_TEXT_MAX_LENGTH),
    status: knownOr(params.get(PARAMETERS.status), STATUSES, DEFAULT_TICKET_LIST_FILTERS.status),
    types: distinctValues(params, PARAMETERS.types).filter((type) => TYPES.includes(type)),
    labels: distinctValues(params, PARAMETERS.labels),
    assignees: distinctValues(params, PARAMETERS.assignees),
    media: distinctValues(params, PARAMETERS.media).filter(isMediaKindId),
    automod: params.get(PARAMETERS.automod) === AUTOMOD_SOURCE,
    sort: knownOr(params.get(PARAMETERS.sort), SORTS, DEFAULT_TICKET_LIST_FILTERS.sort),
  };
}

export function withTicketListFilters(search: string, filters: Required<TicketListFilters>): string {
  const params = new URLSearchParams(search);
  for (const name of Object.values(PARAMETERS)) params.delete(name);

  const append = (name: string, value: string, defaultValue: string) => {
    if (value !== defaultValue) params.append(name, value);
  };
  const appendAll = (name: string, values: readonly string[]) => {
    for (const value of values) params.append(name, value);
  };

  append(PARAMETERS.page, String(filters.page), String(DEFAULT_TICKET_LIST_FILTERS.page));
  append(PARAMETERS.search, filters.search, DEFAULT_TICKET_LIST_FILTERS.search);
  append(PARAMETERS.status, filters.status, DEFAULT_TICKET_LIST_FILTERS.status);
  appendAll(PARAMETERS.types, filters.types);
  appendAll(PARAMETERS.labels, filters.labels);
  appendAll(PARAMETERS.assignees, filters.assignees);
  appendAll(PARAMETERS.media, filters.media);
  if (filters.automod) params.append(PARAMETERS.automod, AUTOMOD_SOURCE);
  append(PARAMETERS.sort, filters.sort, DEFAULT_TICKET_LIST_FILTERS.sort);
  return params.toString();
}
