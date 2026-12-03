import { useApplyPunishment } from '@/hooks/data/punishments';
import { usePermissions } from '@/hooks/use-permissions';
import {
  buildPunishmentRequest,
  PunishmentFormError,
  type PunishmentRequestForm,
  type PunishmentRequestType,
} from '@/lib/punishment-request';

interface PunishmentSubmissionTarget {
  readonly playerUuid: string;
  readonly punishmentTypes: readonly PunishmentRequestType[];
  readonly ticketIds?: readonly string[] | undefined;
}

export function usePunishmentSubmission(target: PunishmentSubmissionTarget) {
  const applyPunishment = useApplyPunishment();
  const { canAttachTicketsToNewPunishment } = usePermissions();

  return async (data: PunishmentRequestForm): Promise<void> => {
    const result = buildPunishmentRequest(canAttachTicketsToNewPunishment ? data : { ...data, attachReports: [] }, {
      punishmentTypes: target.punishmentTypes,
      ticketIds: canAttachTicketsToNewPunishment ? target.ticketIds : undefined,
    });
    if (!result.ok) {
      throw new PunishmentFormError(result.issue);
    }
    await applyPunishment.mutateAsync({ uuid: target.playerUuid, request: result.request });
  };
}
