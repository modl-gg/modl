import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { PunishmentType } from '@proto/modl/v1/settings_pb.ts';
import PlayerPunishment, { type PlayerPunishmentData } from '@/components/ui/player-punishment';
import { usePlayer } from '@/hooks/data/players';
import { usePunishmentTypeCatalog } from '@/hooks/use-punishment-type-catalog';
import { hasPunishmentTypes } from '@/lib/punishment-categories';
import { usePunishmentSubmission } from '@/hooks/use-punishment-submission';
import { PERMISSIONS, usePermissions } from '@/hooks/use-permissions';
import type { TicketReply } from './use-ticket-reply';

const INITIAL_PUNISHMENT_FORM: PlayerPunishmentData = {
  selectedPunishmentCategory: undefined,
  selectedSeverity: undefined,
  selectedOffenseLevel: undefined,
  duration: { value: 1, unit: 'days' },
  isPermanent: false,
  reason: '',
  evidence: [],
  staffNotes: '',
  altBlocking: false,
  statWiping: false,
  silentPunishment: false,
  attachReports: [],
  banToLink: '',
};

interface TicketPunishmentPanelProps {
  ticketId: string;
  playerUuid: string;
  playerName: string;
  punishmentTypes: readonly PunishmentType[];
  sendWithPunishment: TicketReply['sendWithPunishment'];
}

export function TicketPunishmentPanel({
  ticketId,
  playerUuid,
  playerName,
  punishmentTypes,
  sendWithPunishment,
}: TicketPunishmentPanelProps) {
  const { t } = useTranslation();
  const { canAttachTicketsToNewPunishment, hasPermission } = usePermissions();
  const [form, setForm] = useState<PlayerPunishmentData>(INITIAL_PUNISHMENT_FORM);
  const catalog = usePunishmentTypeCatalog(punishmentTypes);
  const { data: player } = usePlayer(playerUuid);
  const preparePunishment = usePunishmentSubmission({
    playerUuid,
    punishmentTypes: catalog.punishmentTypes,
    ticketIds: [ticketId],
  });
  const closesReportWithReply = canAttachTicketsToNewPunishment && hasPermission(PERMISSIONS.TICKET_REPLY_ALL);

  const apply = async (data: PlayerPunishmentData): Promise<void> => {
    if (!playerUuid) {
      throw new Error(t('ticket.punishment.noPlayerUuid', { player: playerName }));
    }
    const punishment = preparePunishment(data);
    if (!closesReportWithReply) {
      await punishment();
      return;
    }
    await sendWithPunishment(async (reply) => {
      await punishment(reply === undefined ? undefined : { ticketId, reply });
    });
  };

  if (!hasPunishmentTypes(catalog.permittedTypesByCategory)) return null;

  return (
    <div className="mb-4">
      <div className="mb-3">
        <h4 className="text-sm font-medium text-foreground">
          {t('ticket.punishment.title', { player: playerName || t('ticket.punishment.reportedPlayer') })}
        </h4>
        <p className="text-xs text-muted-foreground">{t('ticket.punishment.description')}</p>
      </div>

      <PlayerPunishment
        playerId={playerUuid}
        playerName={playerName}
        isOnline={player?.presence.isOnline === true}
        data={form}
        onChange={setForm}
        onApply={apply}
        punishmentTypesByCategory={catalog.permittedTypesByCategory}
        isLoading={false}
        compact={false}
      />
    </div>
  );
}
