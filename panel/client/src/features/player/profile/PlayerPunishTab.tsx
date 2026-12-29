import { useState } from 'react';
import PlayerPunishment, { type PlayerPunishmentData } from '@/features/punishment/issue/PlayerPunishment';
import type { PunishmentTypeConfig } from '@/features/punishment/issue/punishment-preview';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { usePunishmentSubmission } from '@/features/punishment/issue/use-punishment-submission';
import { usePermissions } from '@/app/session/use-permissions';
import { attachableTickets } from '@/features/punishment/attachable-tickets';
import type { PlayerProfile } from './player-profile';
import type { ProfileLoad } from './use-player-profile';
import type { PunishmentTypesByCategory } from '@/features/punishment/issue/punishment-categories';

interface PlayerPunishTabProps {
  readonly playerId: string;
  readonly profile: PlayerProfile;
  readonly tickets: readonly PlayerTicket[];
  readonly ticketsLoad: ProfileLoad;
  readonly punishmentTypes: readonly PunishmentTypeConfig[];
  readonly permittedTypesByCategory: PunishmentTypesByCategory;
  readonly isLoadingPunishmentTypes: boolean;
}

export function PlayerPunishTab({ playerId, profile, tickets, ticketsLoad, punishmentTypes, permittedTypesByCategory, isLoadingPunishmentTypes }: PlayerPunishTabProps) {
  const [form, setForm] = useState<PlayerPunishmentData>({});
  const { canAttachTicketsToNewPunishment } = usePermissions();
  const preparePunishment = usePunishmentSubmission({
    playerUuid: playerId,
    punishmentTypes,
  });
  const apply = async (data: PlayerPunishmentData): Promise<void> => {
    await preparePunishment(data)();
  };

  return (
    <PlayerPunishment
      playerId={playerId}
      isOnline={profile.isOnline}
      data={form}
      onChange={setForm}
      onApply={apply}
      punishmentTypesByCategory={permittedTypesByCategory}
      isLoading={isLoadingPunishmentTypes}
      availableTickets={canAttachTicketsToNewPunishment ? attachableTickets(tickets, playerId) : []}
      ticketsLoad={canAttachTicketsToNewPunishment ? ticketsLoad : undefined}
    />
  );
}
