import { Fragment, useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { TrashSolid } from '@/components/ui/solid-icons';
import { newOptionProblem, optionProblem, type FormFieldType, type NavigableOption } from '@/features/form/form-field-editing';
import { FORM_OPTION_MAX_LENGTH, type FormSection } from '@/features/form/forms';
import { createLocalId } from '@/lib/local-id';
import { cn } from '@/lib/utils';
import { SectionSelect } from './SectionSelect';

const COLUMNS = 'grid-cols-[minmax(0,1fr)_2.5rem]';
const COLUMNS_WITH_SECTION = 'grid-cols-[minmax(0,1fr)_minmax(0,1fr)_2.5rem]';

export interface EditableOption extends NavigableOption {
  id: string;
}

export function toEditableOption(value: string, section: string): EditableOption {
  return { id: createLocalId('option'), value, section };
}

interface FormOptionsEditorProps {
  type: FormFieldType;
  options: readonly EditableOption[];
  sections: readonly FormSection[];
  onChange: (update: (options: EditableOption[]) => EditableOption[]) => void;
}

export function FormOptionsEditor({ type, options, sections, onChange }: FormOptionsEditorProps) {
  const { t } = useTranslation();
  const [newOption, setNewOption] = useState('');
  const messageId = useId();
  const values = options.map((option) => option.value);
  const problem = newOptionProblem(type, values, newOption);
  const revealsSections = sections.length > 0;
  const row = cn('grid items-center gap-2', revealsSections ? COLUMNS_WITH_SECTION : COLUMNS);

  const change = (id: string, changed: Partial<NavigableOption>) => {
    onChange((current) => current.map((option) => (option.id === id ? { ...option, ...changed } : option)));
  };

  const add = () => {
    if (problem !== null) return;
    onChange((current) => [...current, toEditableOption(newOption.trim(), '')]);
    setNewOption('');
  };

  return (
    <div className="space-y-2">
      <div className={cn(row, 'text-label font-medium')}>
        <span>{t('settings.tickets.options')}</span>
        {revealsSections && options.length > 0 && <span>{t('settings.tickets.showsSection')}</span>}
      </div>
      {options.map((option, index) => {
        const invalid = optionProblem(type, values, index);
        const optionMessageId = `${messageId}-${option.id}`;
        return (
          <Fragment key={option.id}>
            <div className={row}>
              <Input
                value={option.value}
                maxLength={FORM_OPTION_MAX_LENGTH}
                aria-invalid={invalid !== null}
                aria-describedby={invalid === null ? undefined : optionMessageId}
                aria-label={t('settings.tickets.optionN', { n: index + 1 })}
                onChange={(event) => { change(option.id, { value: event.target.value }); }}
              />
              {revealsSections && (
                <SectionSelect
                  value={option.section}
                  sections={sections}
                  aria-label={`${t('settings.tickets.showsSection')}: ${option.value}`}
                  onChange={(section) => { change(option.id, { section }); }}
                />
              )}
              <IconAction
                variant="secondary"
                icon={TrashSolid}
                label={t('settings.tickets.removeOption', { n: index + 1 })}
                destructive
                className="h-10 w-10"
                onClick={() => { onChange((current) => current.filter(({ id }) => id !== option.id)); }}
              />
            </div>
            {invalid !== null && <p id={optionMessageId} className="text-sm font-medium text-destructive-text">{t(`settings.needs.${invalid}`)}</p>}
          </Fragment>
        );
      })}
      <div className={cn('grid items-center gap-2', COLUMNS)}>
        <Input
          value={newOption}
          maxLength={FORM_OPTION_MAX_LENGTH}
          aria-label={t('settings.tickets.addOption')}
          placeholder={t('settings.tickets.addOptionPlaceholder')}
          onChange={(event) => { setNewOption(event.target.value); }}
          onKeyDown={(event) => {
            if (event.key !== 'Enter') return;
            event.preventDefault();
            add();
          }}
        />
        <IconAction
          variant="secondary"
          icon={Plus}
          label={t('settings.tickets.addOption')}
          className="h-10 w-10"
          lockedReason={problem === null ? undefined : t(`settings.needs.${problem}`)}
          onClick={add}
        />
      </div>
    </div>
  );
}
