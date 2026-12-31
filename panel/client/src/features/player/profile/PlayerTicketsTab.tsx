import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { Badge } from '@/components/ui/Badge';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { ProfileRecord, ProfileRecordTitle, profileRecordClasses } from './ProfileRecord';
import { ProfileRecordList } from './ProfileRecordList';
import { keyByContent } from '@/lib/stable-keys';
import { cn } from '@/lib/utils';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { refusalText } from '@/api/refusal-messages';
import { normalizeTicketStatus } from '@/features/ticket/ticket-enums';
import { TicketStatusBadge } from '@/features/ticket/TicketStatusBadge';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { ticketRoutePath } from '@/features/ticket/ticket-view';
import { recentTicketsOf } from './player-profile';
import { useRecentRecords } from './use-recent-records';
import type { ProfileLoad } from './use-player-profile';

function TicketRecord({ playerId, ticket }: { readonly playerId: string; readonly ticket: PlayerTicket }) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const canOpen = ticket.id !== '';
  const label = canOpen ? `#${ticket.id}` : '';
  const isCreator = ticket.creatorUuid === playerId;
  const isReported = ticket.reportedPlayerUuid === playerId;
  const assignees = ticket.assignedTo.join(', ');

  return (
    <div>
      <button
        type="button"
        className={cn(profileRecordClasses(canOpen), 'block w-full text-left focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring')}
        disabled={!canOpen}
        onClick={() => { navigate(ticketRoutePath(ticket.id)); }}
      >
        <ProfileRecord
          heading={(
            <>
              <ProfileRecordTitle>{ticket.subject ?? label}</ProfileRecordTitle>
              <TicketStatusBadge status={normalizeTicketStatus(ticket.status)} />
              {isReported && <StatusBadge intent="warning">{t('player.ticketRoleReported')}</StatusBadge>}
              {keyByContent(ticket.tags, (tag) => tag).map(({ key, item: tag }) => (
                <Badge key={key} variant="outline">{tag}</Badge>
              ))}
            </>
          )}
          facts={[
            isCreator && ticket.reportedPlayer !== undefined ? t('player.ticketReportedPlayer', { name: ticket.reportedPlayer }) : '',
            !isCreator && ticket.creatorName !== undefined ? t('player.ticketCreator', { name: ticket.creatorName }) : '',
            ticket.created === null ? '' : formatDateWithTime(ticket.created),
            label,
            assignees === '' ? '' : t('player.ticketAssignedTo', { staff: assignees }),
          ]}
        />
      </button>
    </div>
  );
}

function TicketRecords({ playerId, tickets, now }: Pick<PlayerTicketsTabProps, 'playerId' | 'tickets' | 'now'>) {
  const { t } = useTranslation();
  const records = useRecentRecords({ records: tickets, recent: recentTicketsOf(tickets, now), idOf: (ticket) => ticket.id });
  return (
    <ProfileRecordList records={records} noneText={t('player.noTickets')} noneRecentText={t('player.noRecentTickets')}>
      {keyByContent(records.shown, (ticket) => ticket.id).map(({ key, item: ticket }) => (
        <TicketRecord key={key} playerId={playerId} ticket={ticket} />
      ))}
    </ProfileRecordList>
  );
}

interface PlayerTicketsTabProps {
  readonly playerId: string;
  readonly tickets: readonly PlayerTicket[];
  readonly load: ProfileLoad;
  readonly isLoading: boolean;
  readonly now: number;
}

export function PlayerTicketsTab({ playerId, tickets, load, isLoading, now }: PlayerTicketsTabProps) {
  const { t } = useTranslation();

  if (isLoading) {
    return (
      <div className="flex justify-center py-8">
        <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
      </div>
    );
  }
  if (load.error !== null) {
    return <LoadFailure message={refusalText(load.error, t, t('common.unknownError'))} retrying={load.retrying} onRetry={load.retry} />;
  }
  return <TicketRecords playerId={playerId} tickets={tickets} now={now} />;
}
