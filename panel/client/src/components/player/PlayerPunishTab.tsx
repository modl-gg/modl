import { useState } from 'react';
import PlayerPunishment, { type PlayerPunishmentData } from '@/components/ui/player-punishment';
import type { PunishmentTypeConfig } from '@/lib/punishment-preview';
import type { PlayerTicket } from '@/hooks/data/tickets';
import { usePunishmentSubmission } from '@/hooks/use-punishment-submission';
import { usePermissions } from '@/hooks/use-permissions';
import { attachableTickets } from '@/lib/attachable-tickets';
import type { PlayerProfile } from './player-profile';
import type { ProfileLoad } from './use-player-profile';
import type { PunishmentTypesByCategory } from '@/lib/punishment-categories';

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
