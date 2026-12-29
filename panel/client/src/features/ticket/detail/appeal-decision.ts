import type { PanelTicket } from '@/features/ticket/tickets';
import type { AppealDecision } from '@/features/punishment/punishment-actions';
import { durationToMilliseconds } from '@/features/punishment/issue/punishment-request';
import type { ReduceDuration } from './ReduceDurationFields';

export interface AppealModification {
  playerUuid: string;
  punishmentId: string;
  modificationType: string;
  newDurationMs?: number;
  successTitleKey: string;
  successDescriptionKey: string;
}

export type AppealModificationResult =
  | { ok: true; modification: AppealModification }
  | { ok: false; issueKey: string };

interface AppealTarget {
  playerUuid: string;
  punishmentId: string;
}

function modificationFor(decision: AppealDecision, reduceDuration: ReduceDuration, target: AppealTarget): AppealModificationResult {
  switch (decision) {
    case 'pardon':
      return {
        ok: true,
        modification: {
          ...target,
          modificationType: 'APPEAL_ACCEPT',
          successTitleKey: 'ticket.punishmentPardoned',
          successDescriptionKey: 'ticket.punishmentPardonedDesc',
        },
      };
    case 'reduce': {
      const newDurationMs = durationToMilliseconds(reduceDuration);
      if (newDurationMs === null || newDurationMs <= 0) {
        return { ok: false, issueKey: 'ticket.reduce.invalidDuration' };
      }
      return {
        ok: true,
        modification: {
          ...target,
          modificationType: 'APPEAL_DURATION_CHANGE',
          newDurationMs,
          successTitleKey: 'ticket.punishmentReduced',
          successDescriptionKey: 'ticket.punishmentReducedDesc',
        },
      };
    }
    case 'reject':
      return {
        ok: true,
        modification: {
          ...target,
          modificationType: 'APPEAL_REJECT',
          successTitleKey: 'ticket.appealRejected',
          successDescriptionKey: 'ticket.appealRejectedDesc',
        },
      };
  }
}

export function appealModificationOf(
  decision: AppealDecision,
  reduceDuration: ReduceDuration,
  ticket: PanelTicket,
): AppealModificationResult {
  const { appealPlayerUuid, appealPunishmentId } = ticket;
  if (appealPlayerUuid === undefined || appealPunishmentId === undefined) {
    return { ok: false, issueKey: 'ticket.appeal.missingTarget' };
  }
  return modificationFor(decision, reduceDuration, { playerUuid: appealPlayerUuid, punishmentId: appealPunishmentId });
}
