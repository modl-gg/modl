import { Link } from 'wouter';
import { useTranslation } from 'react-i18next';
import { formatTimeAgo } from '@/lib/time/date-utils';
import { stripMarkdown } from '@/features/markdown/markdown-utils';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { normalizeTicketStatus } from '@/features/ticket/ticket-enums';
import { TicketStatusBadge } from '@/features/ticket/TicketStatusBadge';
import { ticketRoutePath } from '@/features/ticket/ticket-view';
import type { RecentTicket } from '@/features/dashboard/dashboard';
import { DashboardMeta, DashboardSection, type DashboardFeedState } from './DashboardSection';

interface RecentTicketsSectionProps {
  feed: DashboardFeedState;
  tickets: RecentTicket[];
}

function hasKnownTime(date: Date): boolean {
  return !Number.isNaN(date.getTime()) && date.getTime() !== 0;
}

export function RecentTicketsSection({ feed, tickets }: RecentTicketsSectionProps) {
  const { t } = useTranslation();

  return (
    <DashboardSection
      title={t('dashboard.recentTickets.title')}
      emptyText={t('dashboard.recentTickets.empty')}
      isEmpty={tickets.length === 0}
      feed={feed}
    >
      {tickets.map((ticket) => {
        const status = normalizeTicketStatus(ticket.status);
        return (
        <li key={ticket.id}>
          <Link href={ticketRoutePath(ticket.id)} className="block rounded-md px-2 py-3 hover:bg-muted/50 focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring">
            <div className="flex items-start justify-between gap-2">
              <p className="truncate text-sm font-medium">{ticket.title}</p>
              <div className="flex shrink-0 gap-1">
                {ticket.priority === 'high' && <StatusBadge intent="warning">{t('dashboard.recentTickets.priorityHigh')}</StatusBadge>}
                {status !== 'open' && <TicketStatusBadge status={status} />}
              </div>
            </div>
            {ticket.initialMessage !== '' && (
              <p className="mt-0.5 line-clamp-2 text-sm text-muted-foreground">{stripMarkdown(ticket.initialMessage)}</p>
            )}
            <DashboardMeta
              parts={[
                ticket.playerName || t('search.unknown'),
                hasKnownTime(ticket.createdAt) ? formatTimeAgo(ticket.createdAt) : '',
              ]}
            />
          </Link>
        </li>
        );
      })}
    </DashboardSection>
  );
}
