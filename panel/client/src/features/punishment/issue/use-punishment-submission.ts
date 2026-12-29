import { useApplyPunishment } from '@/features/punishment/punishments';
import { usePermissions } from '@/app/session/use-permissions';
import {
  buildPunishmentRequest,
  PunishmentFormError,
  type PunishmentRequestForm,
  type PunishmentRequestType,
} from '@/features/punishment/issue/punishment-request';
import type { ReportReplyInput } from '@/features/punishment/issue/punishment-wire';

interface PunishmentSubmissionTarget {
  readonly playerUuid: string;
  readonly punishmentTypes: readonly PunishmentRequestType[];
  readonly ticketIds?: readonly string[] | undefined;
}

export type PreparedPunishment = (reportReply?: ReportReplyInput) => Promise<void>;

export function usePunishmentSubmission(target: PunishmentSubmissionTarget): (data: PunishmentRequestForm) => PreparedPunishment {
  const applyPunishment = useApplyPunishment();
  const { canAttachTicketsToNewPunishment } = usePermissions();

  return (data) => {
    const result = buildPunishmentRequest(canAttachTicketsToNewPunishment ? data : { ...data, attachReports: [] }, {
      punishmentTypes: target.punishmentTypes,
      ticketIds: canAttachTicketsToNewPunishment ? target.ticketIds : undefined,
    });
    if (!result.ok) {
      throw new PunishmentFormError(result.issue);
    }
    const { request } = result;
    return async (reportReply) => {
      await applyPunishment.mutateAsync({ uuid: target.playerUuid, request, reportReply });
    };
  };
}
