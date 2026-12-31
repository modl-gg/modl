import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ActionForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { newSettingsEntryId } from '@/features/settings/tickets/settings-ids';
import {
  checkedNavigationTarget,
  hasChoices,
  isFieldDraftComplete,
  optionNavigationOf,
  submittedFormField,
  type FormFieldDraft,
  type FormFieldType,
} from '@/features/form/form-field-editing';
import { FORM_DESCRIPTION_MAX_LENGTH, FORM_FIELD_LABEL_MAX_LENGTH, type FormFieldShape, type FormSection } from '@/features/form/forms';
import { SwitchRow } from '../../layout/SettingFields';
import { FormOptionsEditor, toEditableOption, type EditableOption } from './FormOptionsEditor';
import { SectionSelect } from './SectionSelect';

const FORM_FIELD_TYPE_LABEL_KEYS = {
  text: 'settings.tickets.fieldTypeText',
  textarea: 'settings.tickets.fieldTypeTextarea',
  dropdown: 'settings.tickets.fieldTypeDropdown',
  multiple_choice: 'settings.tickets.fieldTypeMultipleChoice',
  checkbox: 'settings.tickets.fieldTypeCheckbox',
  checkboxes: 'settings.tickets.fieldTypeCheckboxes',
  file_upload: 'settings.tickets.fieldTypeFileUpload',
  description: 'settings.tickets.fieldTypeDescription',
} as const satisfies Record<FormFieldType, string>;

export function formFieldTypeLabelKey(type: FormFieldType) {
  return FORM_FIELD_TYPE_LABEL_KEYS[type];
}

interface FormFieldDialogProps<Type extends FormFieldType> {
  fieldTypes: readonly Type[];
  defaultType: Type;
  field: FormFieldShape<Type> | null;
  sectionId: string;
  sections: readonly FormSection[];
  onSubmit: (field: FormFieldShape<Type>) => void;
  onClose: () => void;
}

export default function FormFieldDialog<Type extends FormFieldType>({
  fieldTypes,
  defaultType,
  field,
  sectionId: initialSectionId,
  sections,
  onSubmit,
  onClose,
}: FormFieldDialogProps<Type>) {
  const { t } = useTranslation();
  const [label, setLabel] = useState(field?.label ?? '');
  const [type, setType] = useState<Type>(field?.type ?? defaultType);
  const [description, setDescription] = useState(field?.description ?? '');
  const [required, setRequired] = useState(field?.required ?? false);
  const [sectionId, setSectionId] = useState(field?.sectionId ?? initialSectionId);
  const [options, setOptions] = useState<EditableOption[]>(() => (field?.options ?? [])
    .map((value) => toEditableOption(value, field?.optionSectionMapping?.[value] ?? '')));
  const [checkedTarget, setCheckedTarget] = useState(() => checkedNavigationTarget(field?.optionSectionMapping));

  const revealableSections = sections.filter((section) => section.id !== sectionId);
  const draft: FormFieldDraft<Type> = {
    id: field?.id ?? '',
    type,
    label,
    description,
    required,
    options: options.map((option) => option.value),
    order: field?.order ?? 0,
    sectionId,
    optionNavigation: optionNavigationOf(type, options, checkedTarget),
  };
  const complete = isFieldDraftComplete(draft);

  const submit = () => {
    onSubmit(submittedFormField({ ...draft, id: field?.id ?? newSettingsEntryId('field') }));
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <EditorDialogContent className="max-h-dvh max-w-lg overflow-y-auto" aria-describedby={undefined}>
        <ActionForm action={{ canSubmit: complete, submit }} className="space-y-5">
          <DialogHeader>
            <DialogTitle>{t(field === null ? 'settings.tickets.addFormField' : 'settings.tickets.editFormField')}</DialogTitle>
          </DialogHeader>
          <Field label={t('settings.tickets.fieldLabel')}>
            {(control) => (
              <Input
                {...control}
                maxLength={FORM_FIELD_LABEL_MAX_LENGTH}
                value={label}
                onChange={(event) => { setLabel(event.target.value); }}
                placeholder={t('settings.tickets.fieldLabelPlaceholder')}
              />
            )}
          </Field>
          <Field label={t('settings.tickets.fieldType')}>
            {(control) => (
              <Select
                value={type}
                onValueChange={(value) => {
                  const selected = fieldTypes.find((candidate) => candidate === value);
                  if (selected !== undefined) setType(selected);
                }}
              >
                <SelectTrigger {...control}><SelectValue /></SelectTrigger>
                <SelectContent>
                  {fieldTypes.map((fieldType) => (
                    <SelectItem key={fieldType} value={fieldType}>{t(formFieldTypeLabelKey(fieldType))}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </Field>
          {type === 'checkbox' && revealableSections.length > 0 && (
            <Field label={t('settings.tickets.showsSection')}>
              {(control) => <SectionSelect {...control} value={checkedTarget} sections={revealableSections} onChange={setCheckedTarget} />}
            </Field>
          )}
          {hasChoices(type) && <FormOptionsEditor type={type} options={options} sections={revealableSections} onChange={setOptions} />}
          <Field label={t('settings.tickets.descriptionOptional')}>
            {(control) => (
              <Input
                {...control}
                maxLength={FORM_DESCRIPTION_MAX_LENGTH}
                value={description}
                onChange={(event) => { setDescription(event.target.value); }}
              />
            )}
          </Field>
          {sections.length > 0 && (
            <Field label={t('settings.tickets.section')}>
              {(control) => <SectionSelect {...control} value={sectionId} sections={sections} onChange={setSectionId} />}
            </Field>
          )}
          <SwitchRow id="form-field-required" label={t('settings.tickets.required')} checked={required} onChange={setRequired} />
          <DialogFooter>
            <Button type="button" variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
            <Button type="submit" disabled={!complete}>{t('common.save')}</Button>
          </DialogFooter>
        </ActionForm>
      </EditorDialogContent>
    </Dialog>
  );
}
