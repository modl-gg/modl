import { findEnforcementEnd, type EnforcementEndKind } from '@/features/punishment/punishment-status';
import { isRecordedPunishment, type PunishmentHistoryEntry } from '@/features/player/profile/player-profile';

export type PunishmentTimeline =
  | { readonly kind: EnforcementEndKind; readonly at: Date | null; readonly elapsedMs: number }
  | { readonly kind: 'waiting' }
  | { readonly kind: 'expired'; readonly at: Date; readonly elapsedMs: number }
  | { readonly kind: 'expires'; readonly at: Date; readonly remainingMs: number }
  | { readonly kind: 'invalidExpiry' }
  | { readonly kind: 'permanent' }
  | { readonly kind: 'duration'; readonly durationMs: number };

function validDate(value: string | Date | null | undefined): Date | null {
  if (value === null || value === undefined || value === '') return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

function expiryTimeline(expiry: string | Date, now: number): PunishmentTimeline {
  const at = validDate(expiry);
  if (at === null) return { kind: 'invalidExpiry' };
  const remainingMs = at.getTime() - now;
  return remainingMs > 0 ? { kind: 'expires', at, remainingMs } : { kind: 'expired', at, elapsedMs: -remainingMs };
}

function pastExpiryTimeline(expiry: string | Date, now: number): PunishmentTimeline | null {
  const at = validDate(expiry);
  if (at === null || at.getTime() > now) return null;
  return { kind: 'expired', at, elapsedMs: now - at.getTime() };
}

function hasStarted(started: string | null): boolean {
  return started !== null && started !== '';
}

export function punishmentTimeline(entry: PunishmentHistoryEntry, now: number): PunishmentTimeline | null {
  const { punishment, effectiveState } = entry;
  const end = findEnforcementEnd(effectiveState.modifications);
  if (end !== undefined) {
    const at = validDate(end.modification.date);
    return { kind: end.kind, at, elapsedMs: at === null ? 0 : now - at.getTime() };
  }
  if (isRecordedPunishment(entry) && !hasStarted(punishment.started)) return { kind: 'waiting' };
  const expiry = effectiveState.effectiveExpiry;
  if (expiry !== null && expiry !== undefined) {
    return effectiveState.effectiveActive ? expiryTimeline(expiry, now) : pastExpiryTimeline(expiry, now);
  }
  const duration = effectiveState.effectiveDuration;
  if (effectiveState.hasModifications && duration !== null && duration !== undefined) {
    return duration <= 0 ? { kind: 'permanent' } : { kind: 'duration', durationMs: duration };
  }
  return null;
}
