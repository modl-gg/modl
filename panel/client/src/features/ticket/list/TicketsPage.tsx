import { useState, useMemo, useCallback, memo } from 'react';
import { Link, useLocation } from 'wouter';
import { useTranslation } from 'react-i18next';
import {
  Search,
  ChevronLeft,
  ChevronRight,
} from 'lucide-react';
import { formatTimeAgo } from '@/lib/time/date-utils';
import { Button } from '@/components/ui/Button';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { Card, CardContent } from '@/components/ui/Card';
import { Input } from '@/components/ui/Input';
import { Checkbox } from '@/components/ui/Checkbox';
import { Skeleton } from '@/components/ui/Skeleton';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/Table';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { useStaff } from '@/features/settings/staff/members/staff';
import { useTicketLabels, type TicketLabel } from '@/features/ticket/ticket-settings';
import {
  useAddTicketTag,
  useBulkUpdateTickets,
  useRemoveTicketTag,
  useTickets,
  type TicketListItem,
} from '@/features/ticket/tickets';
import { useIsMobile } from '@/lib/browser/use-mobile';
import PageContainer from '@/components/ui/PageContainer';
import { PageSlide } from '@/components/ui/Slide';
import { FilterDropdown } from '@/features/ticket/list/FilterDropdown';
import { OPENED_FROM_TICKET_LIST } from '@/features/ticket/list/ticket-list-return';
import { ticketRoutePath, ticketsDepth } from '@/features/ticket/ticket-view';
import { useTicketListFilters } from '@/features/ticket/list/use-ticket-list-filters';
import { useTicketSearchText } from '@/features/ticket/list/use-ticket-search-text';
import { BulkActionBar } from '@/features/ticket/list/BulkActionBar';
import { assignableStaffNames, bulkTicketActions } from '@/features/ticket/list/ticket-bulk-actions';
import { isMediaKindId } from '@/features/media/media-kind';
import { TICKET_CATEGORIES, ticketCategoryLabelKey } from '@/features/ticket/ticket-categories';
import { TICKET_SORTS } from '@/features/ticket/list/ticket-list-filters';
import { toastFailure } from '@/api/failure-toast';
import { refusalText } from '@/api/refusal-messages';
import { allSelected } from '@/features/ticket/list/ticket-selection';
import { pageWindow } from '@/features/ticket/list/page-window';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LabelChip, LabelPicker } from '@/features/ticket/LabelChip';
import { toast } from '@/components/ui/use-toast';
import { usePermissions } from '@/app/session/use-permissions';

type LabelHandler = (ticketId: string, labelName: string) => void;

const SKELETON_ROW_IDS = [1, 2, 3, 4, 5] as const;
const AUTOMOD_SOURCE = 'automod';

const SORT_LABEL_KEYS = {
  newest: 'tickets.newest',
  oldest: 'tickets.oldest',
  'recently-updated': 'tickets.recentlyUpdated',
  'least-recently-updated': 'tickets.leastRecentlyUpdated',
} as const satisfies Record<(typeof TICKET_SORTS)[number], string>;

interface TicketLabelControlsProps {
  ticket: TicketListItem;
  labels: TicketLabel[];
  labelByName: Map<string, TicketLabel>;
  onAddLabel?: LabelHandler | undefined;
  onRemoveLabel?: LabelHandler | undefined;
}

function TicketLabelControls({ ticket, labels, labelByName, onAddLabel, onRemoveLabel }: TicketLabelControlsProps) {
  const availableLabelsForTicket = labels.filter((l) => !ticket.tags.includes(l.name));

  return (
    <>
      {ticket.tags.map((tagName) => (
        <LabelChip
          key={tagName}
          name={tagName}
          color={labelByName.get(tagName)?.color}
          onRemove={onRemoveLabel ? () => onRemoveLabel(ticket.id, tagName) : undefined}
        />
      ))}
      {onAddLabel && availableLabelsForTicket.length > 0 && (
        <div onClick={(e) => e.stopPropagation()}>
          <LabelPicker
            labels={availableLabelsForTicket}
            triggerClassName="md:opacity-0 md:group-hover:opacity-100 focus-visible:opacity-100"
            onPick={(name) => { onAddLabel(ticket.id, name); }}
          />
        </div>
      )}
    </>
  );
}

function TicketSubjectLink({ ticket }: { ticket: TicketListItem }) {
  return (
    <Link
      href={ticketRoutePath(ticket.id)}
      state={OPENED_FROM_TICKET_LIST}
      className="font-medium text-sm rounded-sm hover:underline focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring"
      onClick={(e) => e.stopPropagation()}
    >
      {ticket.subject}
    </Link>
  );
}

interface TicketRowProps {
  ticket: TicketListItem;
  isSelected: boolean;
  labels: TicketLabel[];
  labelByName: Map<string, TicketLabel>;
  onSelect: (ticketId: string) => void;
  onNavigate: (ticketId: string) => void;
  onAddLabel?: LabelHandler | undefined;
  onRemoveLabel?: LabelHandler | undefined;
  ticketMetaLabel: string;
  hiddenLabel: string;
  repliesCountLabel: string;
  selectLabel: string;
}

const TicketRow = memo(({
  ticket,
  isSelected,
  labels,
  labelByName,
  onSelect,
  onNavigate,
  onAddLabel,
  onRemoveLabel,
  ticketMetaLabel,
  hiddenLabel,
  repliesCountLabel,
  selectLabel,
}: TicketRowProps) => {
  const assigneeDisplay = ticket.assignedTo.join(', ');

  return (
    <TableRow
      className={`group border-b border-border hover:bg-muted/50 cursor-pointer ${isSelected ? 'bg-primary/5' : ''}`}
    >
      <TableCell className="w-12 px-3" onClick={(e) => e.stopPropagation()}>
        <Checkbox
          checked={isSelected}
          onCheckedChange={() => onSelect(ticket.id)}
          aria-label={selectLabel}
        />
      </TableCell>
      <TableCell onClick={() => onNavigate(ticket.id)}>
        <div className="flex items-start gap-3">
          <div className="min-w-0 flex-1">
            <div className="flex items-center gap-2 flex-wrap">
              <TicketSubjectLink ticket={ticket} />
              {ticket.hidden && <StatusBadge intent="warning">{hiddenLabel}</StatusBadge>}
              <TicketLabelControls
                ticket={ticket}
                labels={labels}
                labelByName={labelByName}
                onAddLabel={onAddLabel}
                onRemoveLabel={onRemoveLabel}
              />
            </div>
            <div className="text-xs text-muted-foreground mt-0.5">
              {ticketMetaLabel}
            </div>
          </div>
        </div>
      </TableCell>
      <TableCell className="text-right text-sm text-muted-foreground">
        {assigneeDisplay !== '' && (
          <span>{assigneeDisplay}</span>
        )}
      </TableCell>
      <TableCell className="text-right text-sm text-muted-foreground whitespace-nowrap">
        {repliesCountLabel}
      </TableCell>
      <TableCell className="text-right text-sm text-muted-foreground whitespace-nowrap">
        {ticket.lastReply ? formatTimeAgo(new Date(ticket.lastReply.created)) : '-'}
      </TableCell>
    </TableRow>
  );
});

TicketRow.displayName = 'TicketRow';

interface TicketCardProps {
  ticket: TicketListItem;
  isSelected: boolean;
  labels: TicketLabel[];
  labelByName: Map<string, TicketLabel>;
  onSelect: (ticketId: string) => void;
  onNavigate: (ticketId: string) => void;
  onAddLabel?: LabelHandler | undefined;
  onRemoveLabel?: LabelHandler | undefined;
  ticketMetaLabel: string;
  hiddenLabel: string;
  selectLabel: string;
}

const TicketCard = memo(({
  ticket,
  isSelected,
  labels,
  labelByName,
  onSelect,
  onNavigate,
  onAddLabel,
  onRemoveLabel,
  ticketMetaLabel,
  hiddenLabel,
  selectLabel,
}: TicketCardProps) => {
  const assigneeDisplay = ticket.assignedTo.join(', ');

  return (
    <div
      className={`flex items-start gap-3 border-b border-border px-4 py-3 last:border-b-0 ${isSelected ? 'bg-primary/5' : ''}`}
      onClick={() => onNavigate(ticket.id)}
    >
      <div className="pt-0.5" onClick={(e) => e.stopPropagation()}>
        <Checkbox
          checked={isSelected}
          onCheckedChange={() => onSelect(ticket.id)}
          aria-label={selectLabel}
        />
      </div>
      <div className="flex-1 min-w-0 space-y-1">
        <div className="flex flex-wrap items-center gap-2">
          <TicketSubjectLink ticket={ticket} />
          {ticket.hidden && (
            <span className="px-1.5 py-0.5 rounded-md text-xs font-medium bg-warning/10 text-warning">
              {hiddenLabel}
            </span>
          )}
          <TicketLabelControls
            ticket={ticket}
            labels={labels}
            labelByName={labelByName}
            onAddLabel={onAddLabel}
            onRemoveLabel={onRemoveLabel}
          />
        </div>
        <div className="text-xs text-muted-foreground">{ticketMetaLabel}</div>
        {assigneeDisplay !== '' && (
          <div className="text-xs text-muted-foreground">{assigneeDisplay}</div>
        )}
      </div>
    </div>
  );
});

TicketCard.displayName = 'TicketCard';

const TableLoadingSkeleton = () => (
  <div className="divide-y divide-border">
    {SKELETON_ROW_IDS.map((rowId) => (
      <div key={rowId} className="flex items-center gap-3 px-3 py-4">
        <Skeleton className="h-5 w-5 shrink-0" />
        <Skeleton className="h-4 w-4 rounded-full shrink-0" />
        <div className="flex-1 min-w-0 space-y-2">
          <Skeleton className="h-4 w-2/3" />
          <Skeleton className="h-3 w-1/3" />
        </div>
        <Skeleton className="h-4 w-24 hidden md:block" />
        <Skeleton className="h-4 w-16 hidden md:block" />
      </div>
    ))}
  </div>
);

function Tickets() {
  const [, setLocation] = useLocation();
  const isMobile = useIsMobile();
  const { t } = useTranslation();
  const { canListStaff, canTagTickets, hasPermission } = usePermissions();

  const { filters, change } = useTicketListFilters();
  const [selectedTickets, setSelectedTickets] = useState<ReadonlySet<string>>(() => new Set());

  const clearSelection = () => {
    setSelectedTickets(new Set());
  };

  const changeFilters = (patch: Parameters<typeof change>[0]) => {
    change(patch);
    clearSelection();
  };

  const search = useTicketSearchText(filters.search, (text) => { changeFilters({ search: text }); });

  const { data: ticketsResponse, isLoading, isLoadingError, isFetching, refetch: refetchTickets } = useTickets(filters);

  const { data: labelsData } = useTicketLabels();
  const { data: staffData } = useStaff({ enabled: canListStaff });
  const bulkUpdateMutation = useBulkUpdateTickets();
  const { mutate: addTicketTag } = useAddTicketTag();
  const { mutate: removeTicketTag } = useRemoveTicketTag();

  const tickets = ticketsResponse?.tickets ?? [];
  const allVisibleSelected = allSelected(tickets.map((ticket) => ticket.id), selectedTickets);
  const pagination = ticketsResponse?.pagination ?? {
    current: 1,
    total: 1,
    totalTickets: 0,
    hasNext: false,
    hasPrev: false,
  };

  const labels = useMemo(() => labelsData?.value ?? [], [labelsData]);

  const labelByName = useMemo(() => {
    const map = new Map<string, TicketLabel>();
    for (const label of labels) {
      map.set(label.name, label);
    }
    return map;
  }, [labels]);

  const labelFilterOptions = useMemo(
    () => labels.map((l) => ({ value: l.name, label: l.name, color: l.color })),
    [labels]
  );

  const staffMembers = useMemo(
    () => assignableStaffNames(staffData?.staff ?? []).map((name) => ({ value: name, label: name })),
    [staffData]
  );

  const assigneeFilterOptions = useMemo(
    () => [{ value: 'none', label: t('tickets.unassigned') }, ...staffMembers],
    [staffMembers, t]
  );

  const hasActiveFilters =
    filters.search.length > 0 ||
    filters.labels.length > 0 ||
    filters.assignees.length > 0 ||
    filters.types.length > 0 ||
    filters.media.length > 0 ||
    filters.automod;

  const clearAllFilters = () => {
    changeFilters({ search: '', labels: [], assignees: [], types: [], media: [], automod: false });
  };

  const handleSelectAll = () => {
    if (allVisibleSelected) {
      setSelectedTickets(new Set());
    } else {
      setSelectedTickets(new Set(tickets.map((ticket) => ticket.id)));
    }
  };

  const handleSelectTicket = useCallback((ticketId: string) => {
    setSelectedTickets((prev) => {
      const next = new Set(prev);
      if (next.has(ticketId)) {
        next.delete(ticketId);
      } else {
        next.add(ticketId);
      }
      return next;
    });
  }, []);

  const runBulkUpdate = (
    update: Omit<Parameters<typeof bulkUpdateMutation.mutate>[0], 'ticketIds'>,
    successDescription: string,
    failureDescription: string,
  ) => {
    bulkUpdateMutation.mutate(
      { ticketIds: Array.from(selectedTickets), ...update },
      {
        onSuccess: () => {
          toast({ title: t('toast.success'), description: successDescription });
          setSelectedTickets(new Set());
        },
        onError: (error) => {
          toastFailure(error, { title: t('toast.error'), description: refusalText(error, t, failureDescription) });
        },
      },
    );
  };

  const handleBulkMarkAs = (status: 'open' | 'closed') => {
    const statusLabel = status === 'open' ? t('status.open') : t('status.closed');
    runBulkUpdate(
      { locked: status === 'closed' },
      t('tickets.bulkMarkedAs', { count: selectedTickets.size, status: statusLabel }),
      t('tickets.bulkMarkFailed', { status: statusLabel }),
    );
  };

  const handleBulkAddLabels = (labelsToAdd: string[]) => {
    runBulkUpdate(
      { addLabels: labelsToAdd },
      t('tickets.bulkLabelsAdded', { count: selectedTickets.size }),
      t('tickets.bulkLabelsFailed'),
    );
  };

  const handleBulkAssign = (assignees: string[]) => {
    runBulkUpdate(
      { assignees },
      t('tickets.bulkAssigned', { count: selectedTickets.size }),
      t('tickets.bulkAssignFailed'),
    );
  };

  const handleNavigateToTicket = useCallback((ticketId: string) => {
    if (ticketId === '') return;
    setLocation(ticketRoutePath(ticketId), { state: OPENED_FROM_TICKET_LIST });
  }, [setLocation]);

  const handleAddLabel = useCallback((ticketId: string, labelName: string) => {
    addTicketTag({ id: ticketId, tag: labelName }, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: t('tickets.addLabelFailed') });
      },
    });
  }, [addTicketTag, t]);

  const handleRemoveLabel = useCallback((ticketId: string, labelName: string) => {
    removeTicketTag({ id: ticketId, tag: labelName }, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: t('tickets.removeLabelFailed') });
      },
    });
  }, [removeTicketTag, t]);

  const typeOptions = TICKET_CATEGORIES.map((category) => ({ value: category, label: t(ticketCategoryLabelKey(category)) }));

  const mediaOptions = [
    { value: 'replay', label: t('tickets.media.replay') },
    { value: 'voice', label: t('tickets.media.voice') },
  ];
  const sourceOptions = [{ value: AUTOMOD_SOURCE, label: t('tickets.automod') }];

  return (
    <PageContainer>
      <div className="flex flex-col space-y-4">
        <div className="flex flex-col gap-4 md:flex-row md:justify-between md:items-center">
          <h2 className="text-xl font-semibold">{t('tickets.title')}</h2>
          <div className="relative w-full md:w-80">
            <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 h-4 w-4 text-muted-foreground" />
            <Input
              placeholder={t('tickets.searchTickets')}
              aria-label={t('tickets.searchTickets')}
              value={search.text}
              onChange={(e) => { search.type(e.target.value); }}
              className="pl-10"
            />
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2 border-b border-border pb-4">
          <div className="flex items-center gap-1 mr-2">
            <Button
              variant={filters.status === 'open' ? 'secondary' : 'ghost'}
              size="sm"
              onClick={() => { changeFilters({ status: 'open' }); }}
              aria-pressed={filters.status === 'open'}
              className="h-8"
            >
              {ticketsResponse?.counts.open ?? 0} {t('status.open')}
            </Button>
            <Button
              variant={filters.status === 'closed' ? 'secondary' : 'ghost'}
              size="sm"
              onClick={() => { changeFilters({ status: 'closed' }); }}
              aria-pressed={filters.status === 'closed'}
              className="h-8"
            >
              {ticketsResponse?.counts.closed ?? 0} {t('status.closed')}
            </Button>
          </div>

          <div className="hidden md:block h-6 w-px bg-border mx-1" />

          <FilterDropdown
            label={t('tickets.label')}
            options={labelFilterOptions}
            selected={filters.labels}
            onChange={(labelNames) => { changeFilters({ labels: labelNames }); }}
            multiSelect
          />

          <FilterDropdown
            label={t('tickets.assignee')}
            options={assigneeFilterOptions}
            selected={filters.assignees}
            onChange={(assignees) => { changeFilters({ assignees }); }}
            multiSelect
          />

          <FilterDropdown
            label={t('table.type')}
            options={typeOptions}
            selected={filters.types}
            onChange={(types) => { changeFilters({ types }); }}
            multiSelect
          />

          <FilterDropdown
            label={t('tickets.media.label')}
            options={mediaOptions}
            selected={filters.media}
            onChange={(media) => { changeFilters({ media: media.filter(isMediaKindId) }); }}
            multiSelect
          />

          <FilterDropdown
            label={t('tickets.source')}
            options={sourceOptions}
            selected={filters.automod ? [AUTOMOD_SOURCE] : []}
            onChange={(sources) => { changeFilters({ automod: sources.includes(AUTOMOD_SOURCE) }); }}
            multiSelect
          />

          <Select value={filters.sort} onValueChange={(sort) => { changeFilters({ sort }); }}>
            <SelectTrigger className="w-44 h-8 md:ml-auto" aria-label={t('tickets.sort')}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {TICKET_SORTS.map((sort) => (
                <SelectItem key={sort} value={sort}>{t(SORT_LABEL_KEYS[sort])}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        {selectedTickets.size > 0 && (
          <BulkActionBar
            selectedCount={selectedTickets.size}
            onClearSelection={clearSelection}
            onMarkAs={handleBulkMarkAs}
            onAddLabels={handleBulkAddLabels}
            onAssign={handleBulkAssign}
            availableLabels={labels}
            staffMembers={staffMembers}
            actions={bulkTicketActions(hasPermission)}
            isLoading={bulkUpdateMutation.isPending}
          />
        )}

        <Card className="shadow-card">
          <CardContent className="p-0">
            {isLoading ? (
              <TableLoadingSkeleton />
            ) : isLoadingError ? (
              <LoadFailure
                message={t('tickets.listLoadFailed')}
                onRetry={() => { void refetchTickets(); }}
                retrying={isFetching}
              />
            ) : tickets.length === 0 ? (
              <div className="flex flex-col items-center justify-center gap-3 py-8 text-sm text-muted-foreground">
                <span>{t('tickets.noTickets')}</span>
                {hasActiveFilters && (
                  <Button variant="secondary" size="sm" onClick={clearAllFilters}>
                    {t('tickets.clearFilters')}
                  </Button>
                )}
              </div>
            ) : isMobile ? (
              <div>
                <label className="flex items-center gap-3 border-b border-border px-4 py-3 text-sm text-muted-foreground">
                  <Checkbox
                    checked={allVisibleSelected}
                    onCheckedChange={handleSelectAll}
                  />
                  {t('common.selectAll')}
                </label>
                {tickets.map((ticket) => (
                  <TicketCard
                    key={ticket.id}
                    ticket={ticket}
                    isSelected={selectedTickets.has(ticket.id)}
                    labels={labels}
                    labelByName={labelByName}
                    onSelect={handleSelectTicket}
                    onNavigate={handleNavigateToTicket}
                    onAddLabel={canTagTickets ? handleAddLabel : undefined}
                    onRemoveLabel={canTagTickets ? handleRemoveLabel : undefined}
                    ticketMetaLabel={t('tickets.ticketMeta', { id: ticket.id, timeAgo: formatTimeAgo(new Date(ticket.date)), by: ticket.reportedByName || ticket.reportedBy })}
                    hiddenLabel={t('tickets.hidden')}
                    selectLabel={t('tickets.selectTicket', { ticket: ticket.id })}
                  />
                ))}
              </div>
            ) : (
              <Table>
                <TableHeader>
                  <TableRow className="hover:bg-transparent">
                    <TableHead className="w-12 px-3">
                      <Checkbox
                        checked={allVisibleSelected}
                        onCheckedChange={handleSelectAll}
                        aria-label={t('common.selectAll')}
                      />
                    </TableHead>
                    <TableHead>{t('table.ticket')}</TableHead>
                    <TableHead className="text-right">{t('table.assignee')}</TableHead>
                    <TableHead className="text-right">{t('common.replies')}</TableHead>
                    <TableHead className="text-right">{t('table.lastReply')}</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {tickets.map((ticket) => (
                    <TicketRow
                      key={ticket.id}
                      ticket={ticket}
                      isSelected={selectedTickets.has(ticket.id)}
                      labels={labels}
                      labelByName={labelByName}
                      onSelect={handleSelectTicket}
                      onNavigate={handleNavigateToTicket}
                      onAddLabel={canTagTickets ? handleAddLabel : undefined}
                      onRemoveLabel={canTagTickets ? handleRemoveLabel : undefined}
                      ticketMetaLabel={t('tickets.ticketMeta', { id: ticket.id, timeAgo: formatTimeAgo(new Date(ticket.date)), by: ticket.reportedByName || ticket.reportedBy })}
                      hiddenLabel={t('tickets.hidden')}
                      repliesCountLabel={t('common.replyCount', { count: ticket.replyCount })}
                      selectLabel={t('tickets.selectTicket', { ticket: ticket.id })}
                    />
                  ))}
                </TableBody>
              </Table>
            )}
          </CardContent>
        </Card>

        {pagination.total > 1 && (
          <div className="flex flex-col space-y-2 md:flex-row md:space-y-0 md:justify-between md:items-center">
            <div className="text-sm text-muted-foreground text-center md:text-left">
              {t('tickets.showingTickets', { from: ((pagination.current - 1) * filters.limit) + 1, to: Math.min(pagination.current * filters.limit, pagination.totalTickets), count: pagination.totalTickets })}
            </div>
            <div className="flex justify-center space-x-1">
              <Button
                variant="secondary"
                size="sm"
                disabled={!pagination.hasPrev}
                onClick={() => { changeFilters({ page: pagination.current - 1 }); }}
                aria-label={t('tickets.previousPage')}
              >
                <ChevronLeft className="h-4 w-4" aria-hidden="true" />
              </Button>
              {pageWindow(pagination.current, pagination.total).map((page) => (
                <Button
                  key={page}
                  variant={page === pagination.current ? 'default' : 'secondary'}
                  size="sm"
                  onClick={() => { changeFilters({ page }); }}
                  aria-current={page === pagination.current ? 'page' : undefined}
                >
                  {page}
                </Button>
              ))}
              <Button
                variant="secondary"
                size="sm"
                disabled={!pagination.hasNext}
                onClick={() => { changeFilters({ page: pagination.current + 1 }); }}
                aria-label={t('tickets.nextPage')}
              >
                <ChevronRight className="h-4 w-4" aria-hidden="true" />
              </Button>
            </div>
          </div>
        )}
      </div>
    </PageContainer>
  );
}

const TicketsPage = () => <PageSlide depthOf={ticketsDepth}><Tickets /></PageSlide>;

export default TicketsPage;
