import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus, X, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Checkbox } from '@/components/ui/Checkbox';
import { Label } from '@/components/ui/Label';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { useModifyPunishmentTickets } from '@/features/punishment/punishments';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { toast } from '@/components/ui/use-toast';
import { attachableTickets } from '@/features/punishment/attachable-tickets';
import { refusalText } from '@/api/refusal-messages';
import { linkedTicketIds, NO_TICKET_LINK_CHANGES, withTicketAttached, withTicketDetached } from '@/features/punishment/history/ticket-link-changes';
import type { PunishmentHistoryEntry } from '@/features/player/profile/player-profile';
import type { ProfileLoad } from '@/features/player/profile/use-player-profile';
import { ActionFormPanel } from './ActionFormPanel';

interface PunishmentTicketsFormProps {
  readonly playerId: string;
  readonly entry: PunishmentHistoryEntry;
  readonly tickets: readonly PlayerTicket[];
  readonly ticketsLoad: ProfileLoad;
  readonly onClose: () => void;
}

function AttachedTicketRow({ ticketId, ticket, isNew, onRemove }: {
  readonly ticketId: string;
  readonly ticket: PlayerTicket | undefined;
  readonly isNew: boolean;
  readonly onRemove: () => void;
}) {
  const { t } = useTranslation();
  return (
    <div className={`flex items-center justify-between gap-2 rounded-md px-2 py-1 text-sm ${isNew ? 'bg-success/10' : ''}`}>
      <span className="flex min-w-0 items-center gap-2 truncate">
        {ticket === undefined ? ticketId : t('player.ticketWithType', { id: ticketId, type: ticket.type })}
        {ticket !== undefined && (
          <StatusBadge>{ticket.locked ? t('player.ticketClosed') : t('player.ticketOpen')}</StatusBadge>
        )}
      </span>
      <Button variant="ghost" size="icon" className="h-7 w-7 shrink-0" aria-label={t('common.remove')} onClick={onRemove}>
        <X className="h-4 w-4" />
      </Button>
    </div>
  );
}

export function PunishmentTicketsForm({ playerId, entry, tickets, ticketsLoad, onClose }: PunishmentTicketsFormProps) {
  const { t } = useTranslation();
  const modifyTickets = useModifyPunishmentTickets();
  const [changes, setChanges] = useState(NO_TICKET_LINK_CHANGES);
  const [modifyAssociated, setModifyAssociated] = useState(true);
  const fieldId = useId();
  const effectiveIds = linkedTicketIds(entry.punishment.attachedTicketIds, changes);
  const available = attachableTickets(tickets, playerId).filter((ticket) => !effectiveIds.includes(ticket.id));

  const submit = () => {
    modifyTickets.mutate({
      uuid: playerId,
      punishmentId: entry.punishment.id,
      addTicketIds: [...changes.added],
      removeTicketIds: [...changes.removed],
      modifyAssociatedTickets: modifyAssociated,
    }, {
      onSuccess: () => {
        toast({ title: t('player.ticketsUpdated') });
        onClose();
      },
      onError: (error) => {
        toast({ title: t('player.modifyTicketsFailed'), description: refusalText(error, t, t('common.unknownError')), variant: 'destructive' });
      },
    });
  };

  return (
    <ActionFormPanel
      title={t('player.modifyLinkedTickets')}
      submitLabel={modifyTickets.isPending
        ? <><Loader2 className="h-4 w-4 animate-spin" />{t('punishment.applying')}</>
        : t('player.applyChanges')}
      canSubmit={(changes.added.length > 0 || changes.removed.length > 0) && !modifyTickets.isPending}
      onSubmit={submit}
      onCancel={onClose}
    >
      <div className="space-y-1">
        <p className="text-xs font-medium text-muted-foreground">{t('player.attachedTickets')}</p>
        {effectiveIds.length === 0 ? (
          <p className="text-sm text-muted-foreground">{t('player.noTicketsAttached')}</p>
        ) : (
          <div className="space-y-1">
            {effectiveIds.map((ticketId) => (
              <AttachedTicketRow
                key={ticketId}
                ticketId={ticketId}
                ticket={tickets.find((ticket) => ticket.id === ticketId)}
                isNew={changes.added.includes(ticketId)}
                onRemove={() => { setChanges((current) => withTicketDetached(current, ticketId)); }}
              />
            ))}
          </div>
        )}
      </div>

      <div className="space-y-1">
        <p className="text-xs font-medium text-muted-foreground">{t('player.addTickets')}</p>
        {ticketsLoad.error !== null ? (
          <LoadFailure
            className="py-2"
            message={refusalText(ticketsLoad.error, t, t('common.unknownError'))}
            retrying={ticketsLoad.retrying}
            onRetry={ticketsLoad.retry}
          />
        ) : available.length === 0 ? (
          <p className="text-sm text-muted-foreground">{t('player.noOpenReports')}</p>
        ) : (
          <div className="space-y-1 max-h-32 overflow-y-auto">
            {available.map((ticket) => (
              <button
                type="button"
                key={ticket.id}
                className="flex w-full items-center justify-between gap-2 rounded-md px-2 py-1 text-left text-sm hover:bg-muted/50"
                aria-label={t('player.addTicketNamed', { ticket: ticket.id })}
                onClick={() => { setChanges((current) => withTicketAttached(current, ticket.id)); }}
              >
                <span className="truncate">{t('player.ticketWithType', { id: ticket.id, type: ticket.type })}</span>
                <Plus className="h-4 w-4 shrink-0 text-muted-foreground" />
              </button>
            ))}
          </div>
        )}
      </div>

      <div className="flex items-center gap-2">
        <Checkbox
          id={`${fieldId}-modify-associated`}
          checked={modifyAssociated}
          onCheckedChange={(checked) => setModifyAssociated(checked === true)}
        />
        <Label htmlFor={`${fieldId}-modify-associated`} className="font-normal">{t('player.modifyAssociatedTickets')}</Label>
      </div>
    </ActionFormPanel>
  );
}
