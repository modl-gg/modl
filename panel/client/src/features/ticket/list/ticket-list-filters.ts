import type { MediaKindId } from '@/features/media/media-kind.ts';

export const TICKET_SORTS = ['newest', 'oldest', 'recently-updated', 'least-recently-updated'] as const;

export interface TicketListFilters {
  page?: number;
  limit?: number;
  search?: string;
  status?: string;
  types?: readonly string[];
  labels?: readonly string[];
  assignees?: readonly string[];
  media?: readonly MediaKindId[];
  automod?: boolean;
  sort?: string;
}

export const DEFAULT_TICKET_LIST_FILTERS = {
  page: 1,
  limit: 25,
  search: '',
  status: 'open',
  types: [],
  labels: [],
  assignees: [],
  media: [],
  automod: false,
  sort: 'newest',
} as const satisfies Required<TicketListFilters>;
