import type { ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { NO_NAVIGATION } from '@/features/form/form-field-editing';
import type { FormSection } from '@/features/form/forms';

interface SectionSelectProps extends Omit<ComponentProps<typeof SelectTrigger>, 'value' | 'onChange' | 'children'> {
  value: string;
  sections: readonly FormSection[];
  onChange: (sectionId: string) => void;
}

export function SectionSelect({ value, sections, onChange, ...trigger }: SectionSelectProps) {
  const { t } = useTranslation();
  return (
    <Select value={sections.some((section) => section.id === value) ? value : NO_NAVIGATION} onValueChange={(next) => { onChange(next === NO_NAVIGATION ? '' : next); }}>
      <SelectTrigger {...trigger}><SelectValue /></SelectTrigger>
      <SelectContent>
        <SelectItem value={NO_NAVIGATION}>{t('settings.tickets.noNavigation')}</SelectItem>
        {sections.map((section) => <SelectItem key={section.id} value={section.id}>{section.title}</SelectItem>)}
      </SelectContent>
    </Select>
  );
}
