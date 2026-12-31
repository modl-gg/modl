import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ArrowLeft } from 'lucide-react';
import { describeError } from '@/api/http-error';
import { usePermissions } from '@/app/session/use-permissions';
import { Button } from '@/components/ui/Button';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { usePlayer } from '@/features/player/players';
import PlayerPunishment from '@/features/punishment/issue/PlayerPunishment';
import { usePunishmentSubmission } from '@/features/punishment/issue/use-punishment-submission';
import type { PlayerPunishmentData } from '@/features/punishment/issue/PlayerPunishment';
import type { PanelTicket } from '@/features/ticket/tickets';
import { closesTicket, type ResolvedChoice } from '../messages/quick-actions';
import { LabeledReply } from './ReplyFields';
import { hasReply } from './reply-state';
import type { TicketPunishing } from './use-ticket-punishing';
import type { TicketReply } from './use-ticket-reply';

interface TicketPunishViewProps {
  ticket: PanelTicket;
  choice: ResolvedChoice;
  punishing: TicketPunishing;
  reply: TicketReply;
  canReply: boolean;
  onBack: () => void;
}

export function TicketPunishView({ ticket, choice, punishing, reply, canReply, onBack }: TicketPunishViewProps) {
  const { t } = useTranslation();
  const { canAttachTicketsToNewPunishment } = usePermissions();
  const { data: player } = usePlayer(ticket.reportedPlayerUuid);
  const { form, setForm, catalog, punishmentTypes } = punishing;
  const preparePunishment = usePunishmentSubmission({
    playerUuid: ticket.reportedPlayerUuid,
    punishmentTypes: catalog.punishmentTypes,
    ticketIds: [ticket.id],
  });
  const [isApplying, setIsApplying] = useState(false);
  const sendsReply = canReply && hasReply(reply.draft);
  const closes = canAttachTicketsToNewPunishment || (sendsReply && closesTicket(choice));

  const punishAndReply = async (data: PlayerPunishmentData): Promise<void> => {
    const punish = preparePunishment(data);
    if (canAttachTicketsToNewPunishment && canReply) {
      await reply.sendWithPunishment(choice, async (sent) => {
        await punish(sent === undefined ? undefined : { ticketId: ticket.id, reply: sent });
      });
      return;
    }
    await punish();
    if (!sendsReply) {
      onBack();
      return;
    }
    punishing.finish();
    reply.submit(choice);
  };

  const apply = async (data: PlayerPunishmentData): Promise<void> => {
    setIsApplying(true);
    try {
      await punishAndReply(data);
    } finally {
      setIsApplying(false);
    }
  };

  return (
    <section
      aria-label={t('ticket.punishment.title', { player: ticket.reportedPlayer || t('ticket.punishment.reportedPlayer') })}
      className="min-h-0 flex-1 space-y-5 overflow-y-auto overscroll-contain p-3 lg:p-5"
    >
      <div className="flex items-center gap-2">
        <Button variant="ghost" size="icon" className="-ml-2 h-8 w-8 shrink-0" disabled={isApplying} onClick={onBack} aria-label={t('common.back')}>
          <ArrowLeft className="h-4 w-4" />
        </Button>
        <h3 className="min-w-0 wrap-anywhere text-label font-semibold">
          {t('ticket.punishment.title', { player: ticket.reportedPlayer || t('ticket.punishment.reportedPlayer') })}
        </h3>
      </div>

      {punishmentTypes.isLoadingError ? (
        <LoadFailure
          message={describeError(punishmentTypes.error, t('common.unknownError'))}
          retrying={punishmentTypes.isFetching}
          onRetry={() => { void punishmentTypes.refetch(); }}
        />
      ) : (
        <PlayerPunishment
          playerId={ticket.reportedPlayerUuid}
          isOnline={player?.presence.isOnline === true}
          data={form}
          onChange={setForm}
          onApply={apply}
          punishmentTypesByCategory={catalog.permittedTypesByCategory}
          applyLabel={(punishment) => (closes ? t('ticket.punishment.andClose', { punishment }) : punishment)}
        >
          {canReply && <LabeledReply ticketId={ticket.id} reply={reply} />}
        </PlayerPunishment>
      )}
    </section>
  );
}
