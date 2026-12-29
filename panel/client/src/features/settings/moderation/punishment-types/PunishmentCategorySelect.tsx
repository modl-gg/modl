import { useTranslation } from 'react-i18next';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { PUNISHMENT_CATEGORY_LABEL_KEYS } from '@/features/punishment/punishment-category-labels';
import { CUSTOM_PUNISHMENT_CATEGORIES, isCustomPunishmentCategory, type CustomPunishmentCategory } from './punishment-types';

const CUSTOM_CATEGORY_LABEL_KEYS: Record<CustomPunishmentCategory, string> = {
  Gameplay: PUNISHMENT_CATEGORY_LABEL_KEYS.gameplay,
  Social: PUNISHMENT_CATEGORY_LABEL_KEYS.social,
};

interface PunishmentCategorySelectProps {
  id: string;
  value: string;
  onChange: (category: CustomPunishmentCategory) => void;
}

export function PunishmentCategorySelect({ id, value, onChange }: PunishmentCategorySelectProps) {
  const { t } = useTranslation();
  return (
    <Select
      value={value}
      onValueChange={(category) => {
        if (isCustomPunishmentCategory(category)) onChange(category);
      }}
    >
      <SelectTrigger id={id}>
        <SelectValue />
      </SelectTrigger>
      <SelectContent>
        {CUSTOM_PUNISHMENT_CATEGORIES.map((category) => (
          <SelectItem key={category} value={category}>{t(CUSTOM_CATEGORY_LABEL_KEYS[category])}</SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
