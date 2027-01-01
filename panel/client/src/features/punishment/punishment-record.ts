import { derivePunishmentStatus } from './punishment-status.ts';

type RecordedPunishment = Parameters<typeof derivePunishmentStatus>[0] & { readonly id: string; readonly issued?: string | null | undefined };

export interface PunishmentTotals {
  readonly all: number;
  readonly current: number;
}

export interface PunishmentRecord {
  readonly active: number;
  readonly past: number;
  readonly newestId: string | undefined;
}

function issuedAt({ issued }: RecordedPunishment): number {
  return issued ? new Date(issued).getTime() : 0;
}

export function punishmentRecordOf(punishments: readonly RecordedPunishment[], totals: PunishmentTotals, now: number): PunishmentRecord {
  const isActive = (punishment: RecordedPunishment) => {
    const status = derivePunishmentStatus(punishment, now);
    return status === 'active' || status === 'unstarted';
  };
  const active = punishments.filter(isActive);
  const [newest] = (active.length > 0 ? active : [...punishments]).toSorted((a, b) => issuedAt(b) - issuedAt(a));
  const activeCount = totals.current > punishments.length ? totals.current : active.length;
  return { active: activeCount, past: totals.all - activeCount, newestId: newest?.id };
}
