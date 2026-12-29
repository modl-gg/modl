import { findEnforcementEnd, latestDurationChange, type PunishmentModificationLike } from './punishment-status.ts';
import { PERMISSIONS } from '@/app/session/permissions.ts';
import { isPermanentUntilIdentityChange, type PunishmentTypeConfig } from './issue/punishment-preview.ts';

export type AppealDecision = 'pardon' | 'reduce' | 'reject';

export type ModificationType =
  | 'MANUAL_DURATION_CHANGE'
  | 'MANUAL_PARDON'
  | 'SET_ALT_BLOCKING_TRUE'
  | 'SET_ALT_BLOCKING_FALSE'
  | 'SET_WIPING_TRUE'
  | 'SET_WIPING_FALSE'
  | 'SET_VOICE_MUTE_TRUE'
  | 'SET_VOICE_MUTE_FALSE';

export const APPROVAL_NEEDS_PARDON_CODE = 'APPEAL_APPROVAL_NEEDS_PARDON';
export const SHORTENING_NEEDS_PARDON_CODE = 'PUNISHMENT_SHORTENING_NEEDS_PARDON';
export const APPEAL_REDUCTION_NOT_SHORTER_CODE = 'APPEAL_REDUCTION_NOT_SHORTER';
export const PUNISHMENT_ENDED_CODE = 'PUNISHMENT_ENDED';

const KICK_ORDINAL = 0;
const LATEST_END = Date.parse('9999-12-31T23:59:59.999Z');

export type PermissionCheck = (permission: string) => boolean;

interface PunishmentOptions {
  readonly altBlocking?: boolean | undefined;
  readonly statWiping?: boolean | undefined;
  readonly voiceMute?: boolean | undefined;
}

export interface ShortenablePunishment {
  readonly typeOrdinal: number;
  readonly started?: string | null | undefined;
  readonly duration?: number | null | undefined;
  readonly unstarted?: boolean | undefined;
  readonly modifications: readonly PunishmentModificationLike[];
}

type ModifiablePunishment = PunishmentOptions & ShortenablePunishment;

const MODIFICATION_PERMISSIONS = {
  MANUAL_DURATION_CHANGE: PERMISSIONS.PUNISHMENT_MODIFY_DURATION,
  MANUAL_PARDON: PERMISSIONS.PUNISHMENT_MODIFY_PARDON,
  SET_ALT_BLOCKING_TRUE: PERMISSIONS.PUNISHMENT_MODIFY_OPTIONS,
  SET_ALT_BLOCKING_FALSE: PERMISSIONS.PUNISHMENT_MODIFY_OPTIONS,
  SET_WIPING_TRUE: PERMISSIONS.PUNISHMENT_MODIFY_OPTIONS,
  SET_WIPING_FALSE: PERMISSIONS.PUNISHMENT_MODIFY_OPTIONS,
  SET_VOICE_MUTE_TRUE: PERMISSIONS.PUNISHMENT_MODIFY_OPTIONS,
  SET_VOICE_MUTE_FALSE: PERMISSIONS.PUNISHMENT_MODIFY_OPTIONS,
} as const satisfies Record<ModificationType, string>;

const SHORTENING_PERMISSIONS = [PERMISSIONS.PUNISHMENT_MODIFY_DURATION, PERMISSIONS.PUNISHMENT_MODIFY_PARDON] as const;

const APPEAL_DECISION_PERMISSIONS = {
  pardon: [PERMISSIONS.PUNISHMENT_MODIFY_PARDON],
  reduce: SHORTENING_PERMISSIONS,
  reject: [PERMISSIONS.PUNISHMENT_MODIFY],
} as const satisfies Record<AppealDecision, readonly string[]>;

function timeOf(value: string | null | undefined): number | null {
  if (value === null || value === undefined || value === '') return null;
  const time = new Date(value).getTime();
  return Number.isNaN(time) ? null : time;
}

export function canShorten(has: PermissionCheck): boolean {
  return SHORTENING_PERMISSIONS.every((permission) => has(permission));
}

function timed(durationMs: number | null | undefined): number | null {
  return durationMs !== null && durationMs !== undefined && durationMs > 0 ? durationMs : null;
}

function saturatedPlus(base: number, durationMs: number): number {
  return base >= LATEST_END || durationMs > LATEST_END - base ? LATEST_END : base + durationMs;
}

function currentDuration(punishment: ShortenablePunishment, durationChange: PunishmentModificationLike | undefined): number | null {
  return timed(durationChange === undefined ? punishment.duration : durationChange.effectiveDuration);
}

function timeOfModification(modification: PunishmentModificationLike): number | null {
  const { date } = modification;
  return date instanceof Date ? date.getTime() : timeOf(date);
}

function clockStart(started: number, durationChange: PunishmentModificationLike | undefined): number {
  const changedAt = durationChange === undefined ? null : timeOfModification(durationChange);
  return changedAt !== null && changedAt > started ? changedAt : started;
}

export function endsEarlierWith(punishment: ShortenablePunishment, newDurationMs: number, now: number): boolean {
  const newDuration = timed(newDurationMs);
  if (isKickOrLifted(punishment) || newDuration === null) return false;
  const durationChange = latestDurationChange(punishment.modifications);
  const duration = currentDuration(punishment, durationChange);
  if (duration === null) return true;
  const started = timeOf(punishment.started);
  if (started === null || punishment.unstarted === true) return newDuration < duration;
  const currentEnd = saturatedPlus(clockStart(started, durationChange), duration);
  const newEnd = saturatedPlus(started > now ? started : now, newDuration);
  return newEnd < currentEnd;
}

function isKickOrLifted(punishment: ShortenablePunishment): boolean {
  return punishment.typeOrdinal === KICK_ORDINAL || findEnforcementEnd(punishment.modifications) !== undefined;
}

export function hasEnded(punishment: ShortenablePunishment, now: number): boolean {
  if (isKickOrLifted(punishment)) return true;
  const started = timeOf(punishment.started);
  if (started === null || punishment.unstarted === true) return false;
  const durationChange = latestDurationChange(punishment.modifications);
  const duration = currentDuration(punishment, durationChange);
  return duration !== null && saturatedPlus(clockStart(started, durationChange), duration) <= now;
}

function onlyShortensFurther(punishment: ShortenablePunishment, now: number): boolean {
  return endsEarlierWith(punishment, Number.MAX_SAFE_INTEGER, now);
}

export function allowedModifications(
  has: PermissionCheck,
  punishment: ModifiablePunishment,
  punishmentType: PunishmentTypeConfig | null | undefined,
  now: number,
): ModificationType[] {
  const offered: ModificationType[] = [];
  if (!hasEnded(punishment, now) && (canShorten(has) || !onlyShortensFurther(punishment, now))) offered.push('MANUAL_DURATION_CHANGE');
  if (!isKickOrLifted(punishment)) offered.push('MANUAL_PARDON');
  if (punishmentType && !isPermanentUntilIdentityChange(punishmentType)) {
    if (punishmentType.canBeAltBlocking === true) {
      offered.push(punishment.altBlocking === true ? 'SET_ALT_BLOCKING_FALSE' : 'SET_ALT_BLOCKING_TRUE');
    }
    if (punishmentType.canBeStatWiping === true) {
      offered.push(punishment.statWiping === true ? 'SET_WIPING_FALSE' : 'SET_WIPING_TRUE');
    }
  }
  if (punishment.voiceMute !== undefined) {
    offered.push(punishment.voiceMute ? 'SET_VOICE_MUTE_FALSE' : 'SET_VOICE_MUTE_TRUE');
  }
  return offered.filter((type) => has(MODIFICATION_PERMISSIONS[type]));
}

function mayDecideAppeals(has: PermissionCheck): boolean {
  return has(PERMISSIONS.PUNISHMENT_MODIFY) || has(PERMISSIONS.APPEAL_MODIFY) || has(PERMISSIONS.TICKET_REPLY_ALL);
}

export function canDecideAppeal(has: PermissionCheck, decision: AppealDecision): boolean {
  return mayDecideAppeals(has) && APPEAL_DECISION_PERMISSIONS[decision].every((permission) => has(permission));
}

export function appealDecisionNeedsPardon(has: PermissionCheck, decision: AppealDecision): boolean {
  return decision !== 'reject' && mayDecideAppeals(has) && !canDecideAppeal(has, decision);
}

export function showsAppealDecision(has: PermissionCheck, decision: AppealDecision): boolean {
  return canDecideAppeal(has, decision) || appealDecisionNeedsPardon(has, decision);
}
