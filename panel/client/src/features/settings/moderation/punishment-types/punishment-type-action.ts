import { manualPunishmentAt } from '@/features/punishment/manual-punishments.ts';
import {
  OFFENSE_LEVELS,
  actionOfKind,
  durationsInEffect,
  restrictsIdentity,
  type DurationRules,
} from '@/features/punishment/punishment-durations.ts';

export const PUNISHMENT_TYPE_ACTIONS = ['ban', 'mute', 'kick'] as const;
export type PunishmentTypeAction = (typeof PUNISHMENT_TYPE_ACTIONS)[number];

export function punishmentTypeActions(type: DurationRules & { readonly ordinal: number }): PunishmentTypeAction[] {
  const manual = manualPunishmentAt(type.ordinal);
  if (manual !== undefined) return [manual.action === 'blacklist' ? 'ban' : manual.action];
  if (restrictsIdentity(type)) return ['ban'];
  const used = durationsInEffect(type)
    .flatMap((durations) => OFFENSE_LEVELS.map((level) => durations[level].type))
    .flatMap((kind) => (kind === null ? [] : [actionOfKind(kind)]));
  return PUNISHMENT_TYPE_ACTIONS.filter((action) => used.some((candidate) => candidate === action));
}
