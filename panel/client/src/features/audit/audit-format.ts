import type { TFunction } from 'i18next';
import type { AuditPunishmentPhase, StaffDetailPunishment } from '@/features/audit/audit';
import { formatCompactDuration } from '@/lib/time/compact-duration';
import type { PunishmentStatusKind } from '@/features/punishment/punishment-status';

export const MINUTE_MS = 60 * 1000;
export const HOUR_MS = 60 * MINUTE_MS;
export const DAY_MS = 24 * HOUR_MS;

export function pickOption<T extends string>(options: readonly T[], value: string): T | undefined {
  return options.find((option) => option === value);
}

export const MAX_REASON_LENGTH = 500;

export const PHASE_STATUS_KINDS: Readonly<Record<AuditPunishmentPhase, PunishmentStatusKind>> = {
  active: 'active',
  unstarted: 'unstarted',
  ended: 'inactive',
};

export function auditDuration(durationMs: number | null, t: TFunction): string {
  return durationMs === null || durationMs <= 0 ? t('audit.permanent') : formatCompactDuration(durationMs, t);
}

export function auditTimeLeft(expires: Date | null, now: number, t: TFunction): string {
  if (expires === null) return t('audit.permanent');
  const remainingMs = expires.getTime() - now;
  return remainingMs <= 0 ? t('audit.expiring') : t('audit.timeLeft', { duration: formatCompactDuration(remainingMs, t) });
}

export function staffPunishmentDuration(punishment: Pick<StaffDetailPunishment, 'enforced' | 'durationMs'>, t: TFunction): string {
  return punishment.enforced ? auditDuration(punishment.durationMs, t) : '--';
}

export function punishmentTypeBadgeVariant(banLike: boolean): 'destructive' | 'secondary' {
  return banLike ? 'destructive' : 'secondary';
}
