export type PunishmentCategoryId = 'gameplay' | 'social' | 'administrative';

export const PUNISHMENT_CATEGORY_LABEL_KEYS: Readonly<Record<PunishmentCategoryId, string>> = {
  gameplay: 'punishment.categories.gameplay',
  social: 'punishment.categories.social',
  administrative: 'punishment.categories.administrative',
};
