export interface PunishmentOptionFlags {
  readonly altBlocking?: boolean | undefined;
  readonly statWiping?: boolean | undefined;
  readonly silent?: boolean | undefined;
}

export interface PunishmentOptionBadge {
  readonly labelKey: string;
  readonly intent: 'warning' | 'destructive' | 'neutral';
}

interface OptionBadgeRule extends PunishmentOptionBadge {
  readonly flag: keyof PunishmentOptionFlags;
}

const OPTION_BADGE_RULES: readonly OptionBadgeRule[] = [
  { flag: 'altBlocking', labelKey: 'punishment.altBlocking', intent: 'warning' },
  { flag: 'statWiping', labelKey: 'punishment.statWiping', intent: 'destructive' },
  { flag: 'silent', labelKey: 'punishment.silent', intent: 'neutral' },
];

export function punishmentOptionBadges(options: PunishmentOptionFlags): readonly PunishmentOptionBadge[] {
  return OPTION_BADGE_RULES
    .filter(({ flag }) => options[flag] === true)
    .map(({ labelKey, intent }) => ({ labelKey, intent }));
}
