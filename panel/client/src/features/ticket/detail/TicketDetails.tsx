import { useTranslation } from 'react-i18next';
import { Section } from '@/components/ui/Section';
import { ClickablePlayer } from '@/features/player/ClickablePlayer';
import { LabelChip, LabelPicker } from '@/features/ticket/LabelChip';
import { keyByContent } from '@/lib/stable-keys';
import { getAvatarUrl } from '@/features/player/avatars';
import { usePermissions } from '@/app/session/use-permissions';
import { useEmailDelivery } from '@/app/use-public-settings';
import { useTicketLabels } from '@/features/ticket/ticket-settings';
import {
  useAddTicketTag,
  useRemoveTicketTag,
  type PanelTicket,
} from '@/features/ticket/tickets';
import { toastFailure } from '@/api/failure-toast';
import { formatDate } from '@/lib/time/date-utils';
import { ClaimTicketNotice } from '../ClaimTicketNotice';
import { PlayerRecord } from './PlayerRecord';
import { TicketAssignment } from './TicketAssignment';
import { DetailRow, DetailRows } from './DetailRows';
import { isReportCategory, type TicketCategory } from '@/features/ticket/ticket-categories';

function TicketLabels({ ticket }: { ticket: PanelTicket }) {
  const { t } = useTranslation();
  const { canTagTickets } = usePermissions();
  const { data } = useTicketLabels();
  const availableLabels = data?.value ?? [];
  const addTag = useAddTicketTag();
  const removeTag = useRemoveTicketTag();
  const unusedLabels = availableLabels.filter((label) => !ticket.tags.includes(label.name));

  const add = (tag: string) => {
    addTag.mutate({ id: ticket.id, tag }, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: t('tickets.addLabelFailed') });
      },
    });
  };

  const remove = (tag: string) => {
    removeTag.mutate({ id: ticket.id, tag }, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: t('tickets.removeLabelFailed') });
      },
    });
  };

  if (ticket.tags.length === 0 && !(canTagTickets && unusedLabels.length > 0)) return null;

  return (
    <Section title={t('settings.pages.labels')} className="space-y-2 border-t pt-6">
      <div className="flex flex-wrap items-center gap-2">
        {keyByContent(ticket.tags, (tag) => tag).map(({ key, item: tag }) => (
          <LabelChip
            key={key}
            name={tag}
            color={availableLabels.find((label) => label.name === tag)?.color}
            onRemove={canTagTickets ? () => {
              remove(tag);
            } : undefined}
          />
        ))}
        {canTagTickets && <LabelPicker labels={unusedLabels} onPick={add} />}
      </div>
    </Section>
  );
}

function PlayerName({ uuid, name }: { uuid: string; name: string }) {
  return (
    <span>
      {uuid !== '' && <img src={getAvatarUrl(uuid, 16)} alt="" className="mr-1.5 inline h-4 w-4 rounded-sm align-[-3px]" />}
      <ClickablePlayer playerText={name} uuid={uuid || undefined} className="text-sm">{name}</ClickablePlayer>
    </span>
  );
}

interface TicketDetailsProps {
  ticket: PanelTicket;
  category: TicketCategory;
}

export function TicketDetails({ ticket, category }: TicketDetailsProps) {
  const { t } = useTranslation();
  const reportedBy = ticket.reportedBy || t('common.unknown');
  const emailDelivery = useEmailDelivery();
  const requiresVerification = emailDelivery && ticket.emailAuthEnabled && ticket.creatorEmail !== undefined;
  const isUnlinked = !ticket.automated && !ticket.creatorUuid;
  const isWebUser = isUnlinked || ticket.creatorEmail !== undefined;

  return (
    <>
      <DetailRows className="xl:grid-cols-2">
        {isReportCategory(category) && ticket.reportedPlayer && (
          <DetailRow label={t('ticket.summary.reported')}>
            <PlayerName uuid={ticket.reportedPlayerUuid} name={ticket.reportedPlayer} />
          </DetailRow>
        )}
        {isReportCategory(category) && <PlayerRecord uuid={ticket.reportedPlayerUuid} />}
        <DetailRow label={t('ticket.summary.openedBy')}>
          {ticket.creatorUuid ? <PlayerName uuid={ticket.creatorUuid} name={reportedBy} /> : reportedBy}
          {isWebUser && <span className="block text-xs text-muted-foreground">{t('ticket.summary.webUser')}</span>}
        </DetailRow>
        {!ticket.creatorUuid && ticket.creatorEmail !== undefined && (
          <DetailRow label={t('ticket.summary.email')}>{ticket.creatorEmail}</DetailRow>
        )}
        <DetailRow label={t('ticket.summary.date')}>
          {ticket.date > 0 ? formatDate(new Date(ticket.date).toISOString()) : t('common.unknown')}
        </DetailRow>
        <DetailRow label={t('ticket.assignment.label')}>
          <TicketAssignment ticket={ticket} />
        </DetailRow>
      </DetailRows>
      <TicketLabels ticket={ticket} />
      {isUnlinked && (
        <ClaimTicketNotice
          title={t('ticketClaim.staffTitle')}
          commandIntro={t('ticketClaim.staffCommandIntro')}
          ticketId={ticket.id}
          accessKey={requiresVerification ? null : ticket.publicAccessKey}
        />
      )}
    </>
  );
}
