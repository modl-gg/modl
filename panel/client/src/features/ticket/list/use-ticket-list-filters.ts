import { useCallback, useMemo } from 'react';
import { useLocation } from 'wouter';
import { useSearch } from 'wouter/use-browser-location';
import type { TicketListFilters } from '@/features/ticket/list/ticket-list-filters';
import { parseTicketListSearch, withTicketListFilters } from './ticket-list-search';

export interface TicketListFilterControl {
  readonly filters: Required<TicketListFilters>;
  readonly change: (patch: Partial<TicketListFilters>) => void;
}

export function useTicketListFilters(): TicketListFilterControl {
  const search = useSearch();
  const [location, navigate] = useLocation();
  const filters = useMemo(() => parseTicketListSearch(search), [search]);
  const change = useCallback((patch: Partial<TicketListFilters>) => {
    const next = withTicketListFilters(search, { ...filters, page: 1, ...patch });
    navigate(next === '' ? location : `${location}?${next}`, { replace: true });
  }, [filters, location, navigate, search]);
  return { filters, change };
}
