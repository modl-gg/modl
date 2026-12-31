import { useTranslation } from 'react-i18next';
import { Eye, EyeOff, Link2 } from 'lucide-react';
import { toastFailure } from '@/api/failure-toast';
import { usePermissions } from '@/app/session/use-permissions';
import { Badge } from '@/components/ui/Badge';
import { CopyField } from '@/components/ui/CopyButton';
import { IconAction } from '@/components/ui/IconAction';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Popover';
import { toast } from '@/components/ui/use-toast';
import { ticketCategoryLabelKey, type TicketCategory } from '@/features/ticket/ticket-categories';
import { TicketStatusBadge } from '@/features/ticket/TicketStatusBadge';
import { useUpdateTicket, type PanelTicket } from '@/features/ticket/tickets';
import { ticketOpenStateOf } from '../ticket-view';

function ShareTicketLink({ publicUrl }: { publicUrl: string }) {
  const { t } = useTranslation();
  return (
    <Popover>
      <PopoverTrigger asChild>
        <IconAction variant="secondary" icon={Link2} label={t('ticket.shareLink')} />
      </PopoverTrigger>
      <PopoverContent align="end" className="w-96 max-w-[calc(100vw-2rem)] p-3">
        <div className="space-y-2">
          <p className="text-xs text-muted-foreground">{t('ticket.shareLinkDesc')}</p>
          <CopyField
            id="ticket-public-link"
            fieldLabel={t('ticket.publicLinkLabel')}
            value={publicUrl}
            label={t('ticket.copyLink')}
            failureMessage={t('ticket.copyLinkFailed')}
          />
        </div>
      </PopoverContent>
    </Popover>
  );
}

function TicketVisibilityToggle({ ticket }: { ticket: PanelTicket }) {
  const { t } = useTranslation();
  const updateTicket = useUpdateTicket();

  const toggleHidden = () => {
    const hidden = !ticket.hidden;
    updateTicket.mutate({ id: ticket.id, data: { hidden } }, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: t('ticket.visibility.failed') });
      },
      onSuccess: () => {
        toast({ title: hidden ? t('ticket.visibility.hidden') : t('ticket.visibility.unhidden') });
      },
    });
  };

  return (
    <IconAction
      variant="secondary"
      icon={ticket.hidden ? Eye : EyeOff}
      label={ticket.hidden ? t('ticket.visibility.unhide') : t('ticket.visibility.hide')}
      disabled={updateTicket.isPending}
      onClick={toggleHidden}
    />
  );
}

export function TicketHeader({ ticket, category }: { ticket: PanelTicket; category: TicketCategory }) {
  const { t } = useTranslation();
  const { canHideTickets } = usePermissions();

  return (
    <div className="flex items-start justify-between gap-4">
      <div className="min-w-0 space-y-1.5">
        <h1 className="text-xl font-semibold wrap-anywhere">{ticket.subject || t('ticket.noSubject')}</h1>
        <div className="flex flex-wrap items-center gap-2">
          <span className="font-mono text-xs text-muted-foreground">#{ticket.id}</span>
          <Badge variant="outline">{t(ticketCategoryLabelKey(category))}</Badge>
          <TicketStatusBadge status={ticketOpenStateOf(ticket) === 'Open' ? 'open' : 'closed'} />
          {ticket.hidden && <Badge variant="warning">{t('tickets.hidden')}</Badge>}
        </div>
      </div>
      <div className="flex shrink-0 gap-2">
        {ticket.locked && canHideTickets && <TicketVisibilityToggle ticket={ticket} />}
        {ticket.publicUrl && <ShareTicketLink publicUrl={ticket.publicUrl} />}
      </div>
    </div>
  );
}
