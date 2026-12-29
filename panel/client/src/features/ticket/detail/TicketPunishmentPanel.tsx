import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { LoadFailure } from '@/components/ui/LoadFailure';
import PlayerPunishment, { type PlayerPunishmentData } from '@/features/punishment/issue/PlayerPunishment';
import { usePlayer } from '@/features/player/players';
import { usePunishmentTypes } from '@/features/punishment/punishments';
import { usePunishmentTypeCatalog } from '@/features/punishment/issue/use-punishment-type-catalog';
import { describeError } from '@/api/http-error';
import { hasPunishmentTypes } from '@/features/punishment/issue/punishment-categories';
import { usePunishmentSubmission } from '@/features/punishment/issue/use-punishment-submission';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import type { PunishmentWithReply } from './use-ticket-reply';

const INITIAL_PUNISHMENT_FORM: PlayerPunishmentData = {
  selectedTypeOrdinal: undefined,
  selectedSeverity: undefined,
  selectedOffenseLevel: undefined,
  duration: { value: 1, unit: 'days' },
  isPermanent: false,
  reason: '',
  evidence: [],
  staffNotes: '',
  altBlocking: false,
  statWiping: false,
  silentPunishment: undefined,
  attachReports: [],
  banToLink: '',
};

interface TicketPunishmentPanelProps {
  ticketId: string;
  playerUuid: string;
  playerName: string;
  sendWithPunishment: (apply: PunishmentWithReply) => Promise<void>;
}

export function TicketPunishmentPanel({
  ticketId,
  playerUuid,
  playerName,
  sendWithPunishment,
}: TicketPunishmentPanelProps) {
  const { t } = useTranslation();
  const { canAttachTicketsToNewPunishment, canReadPunishmentTypes, hasPermission } = usePermissions();
  const punishmentTypes = usePunishmentTypes({ enabled: canReadPunishmentTypes });
  const [form, setForm] = useState<PlayerPunishmentData>(INITIAL_PUNISHMENT_FORM);
  const catalog = usePunishmentTypeCatalog(punishmentTypes.data);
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

  if (punishmentTypes.isLoadingError) {
    return (
      <LoadFailure
        message={describeError(punishmentTypes.error, t('common.unknownError'))}
        retrying={punishmentTypes.isFetching}
        onRetry={() => { void punishmentTypes.refetch(); }}
      />
    );
  }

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
        isOnline={player?.presence.isOnline === true}
        data={form}
        onChange={setForm}
        onApply={apply}
        punishmentTypesByCategory={catalog.permittedTypesByCategory}
        isLoading={false}
      />
    </div>
  );
}
