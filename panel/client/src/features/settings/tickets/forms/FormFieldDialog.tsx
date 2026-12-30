import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ChevronDown, ChevronRight, Plus, X } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogDescription, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { Switch } from '@/components/ui/Switch';
import { createLocalId } from '@/lib/local-id';
import { newSettingsEntryId } from '@/features/settings/tickets/settings-ids';
import {
  CHECKED_VALUE,
  NO_NAVIGATION,
  newOptionProblem,
  checkedNavigationTarget,
  hasChoices,
  isFieldDraftComplete,
  navigableOptions,
  optionNavigationOf,
  submittedFormField,
  type FormFieldDraft,
  type FormFieldType,
  type NavigableOption,
} from '@/features/form/form-field-editing';
import { FORM_DESCRIPTION_MAX_LENGTH, FORM_FIELD_LABEL_MAX_LENGTH, FORM_OPTION_MAX_LENGTH, type FormFieldShape, type FormSection } from '@/features/form/forms';

export type FormFieldDialogKind = 'ticket' | 'appeal';

interface FormFieldDialogCopy {
  addTitleKey: string;
  editTitleKey: string;
  descriptionKey: string;
  labelPlaceholderKey: string;
  descriptionPlaceholderKey: string;
  navigationDescriptionKey: string;
  noNavigationKey: string;
  addKey: string;
  updateKey: string;
  choosesSection: boolean;
  idPrefix: string;
}

const DIALOG_COPY: Record<FormFieldDialogKind, FormFieldDialogCopy> = {
  ticket: {
    addTitleKey: 'settings.tickets.addFormField',
    editTitleKey: 'settings.tickets.editFormField',
    descriptionKey: 'settings.tickets.fieldDialogDesc',
    labelPlaceholderKey: 'settings.tickets.fieldLabelPlaceholder',
    descriptionPlaceholderKey: 'settings.tickets.fieldDescriptionPlaceholder',
    navigationDescriptionKey: 'settings.tickets.optionNavigationDesc',
    noNavigationKey: 'settings.tickets.noNavigation',
    addKey: 'common.add',
    updateKey: 'common.update',
    choosesSection: false,
    idPrefix: 'ticket-field',
  },
  appeal: {
    addTitleKey: 'settings.appealFormEditor.addFieldTitle',
    editTitleKey: 'settings.appealFormEditor.editFieldTitle',
    descriptionKey: 'settings.appealFormEditor.fieldDialogDesc',
    labelPlaceholderKey: 'settings.appealFormEditor.fieldLabelPlaceholder',
    descriptionPlaceholderKey: 'settings.appealFormEditor.fieldDescriptionPlaceholder',
    navigationDescriptionKey: 'settings.appealFormEditor.optionNavigationDesc',
    noNavigationKey: 'settings.appealFormEditor.noNavigation',
    addKey: 'settings.tickets.addField',
    updateKey: 'settings.appealFormEditor.updateField',
    choosesSection: true,
    idPrefix: 'appeal-field',
  },
};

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

interface EditableOption extends NavigableOption {
  id: string;
}

function toEditableOption(value: string, section: string): EditableOption {
  return { id: createLocalId('option'), value, section };
}

interface NavigationRow {
  key: string;
  label: string;
  target: string;
  choose: (target: string) => void;
}

interface FormFieldDialogProps<Type extends FormFieldType> {
  kind: FormFieldDialogKind;
  fieldTypes: readonly Type[];
  defaultType: Type;
  field: FormFieldShape<Type> | null;
  sectionId: string;
  sections: readonly FormSection[];
  onSubmit: (field: FormFieldShape<Type>) => void;
  onClose: () => void;
}

export default function FormFieldDialog<Type extends FormFieldType>({
  kind,
  fieldTypes,
  defaultType,
  field,
  sectionId: initialSectionId,
  sections,
  onSubmit,
  onClose,
}: FormFieldDialogProps<Type>) {
  const { t } = useTranslation();
  const copy = DIALOG_COPY[kind];
  const [label, setLabel] = useState(field?.label ?? '');
  const [type, setType] = useState<Type>(field?.type ?? defaultType);
  const [description, setDescription] = useState(field?.description ?? '');
  const [required, setRequired] = useState(field?.required ?? false);
  const [sectionId, setSectionId] = useState(field?.sectionId ?? initialSectionId);
  const [options, setOptions] = useState<EditableOption[]>(() => (field?.options ?? [])
    .map((value) => toEditableOption(value, field?.optionSectionMapping?.[value] ?? '')));
  const [checkedTarget, setCheckedTarget] = useState(() => checkedNavigationTarget(field?.optionSectionMapping));
  const [newOption, setNewOption] = useState('');
  const [isNavigationExpanded, setIsNavigationExpanded] = useState(Object.keys(field?.optionSectionMapping ?? {}).length > 0);

  const optionValues = options.map((option) => option.value);
  const choiceField = hasChoices(type);
  const optionNavigation = optionNavigationOf(type, options, checkedTarget);
  const chooseOptionTarget = (optionId: string, target: string) => {
    setOptions((current) => current.map((existing) => (existing.id === optionId ? { ...existing, section: target } : existing)));
  };
  const navigationRows: NavigationRow[] = type === 'checkbox'
    ? [{ key: CHECKED_VALUE, label: t('settings.tickets.checkedOption'), target: checkedTarget, choose: setCheckedTarget }]
    : (choiceField ? navigableOptions(options) : []).map((option) => ({
      key: option.id,
      label: option.value.trim(),
      target: option.section,
      choose: (target: string) => { chooseOptionTarget(option.id, target); },
    }));
  const navigableSections = sections.filter((section) => section.id !== sectionId);
  const draft: FormFieldDraft<Type> = {
    id: field?.id ?? '',
    type,
    label,
    description,
    required,
    options: optionValues,
    order: field?.order ?? 0,
    sectionId,
    optionNavigation,
  };
  const optionProblem = newOptionProblem(type, optionValues, newOption);

  const addOption = () => {
    if (optionProblem !== null) return;
    setOptions((current) => [...current, toEditableOption(newOption.trim(), '')]);
    setNewOption('');
  };

  const submit = () => {
    if (!isFieldDraftComplete(draft)) return;
    onSubmit(submittedFormField({ ...draft, id: field?.id ?? newSettingsEntryId('field') }));
  };

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-w-lg max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{field ? t(copy.editTitleKey) : t(copy.addTitleKey)}</DialogTitle>
          <DialogDescription className="sr-only">{t(copy.descriptionKey)}</DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor={`${copy.idPrefix}-label`}>{t('settings.tickets.fieldLabel')}</Label>
            <Input
              id={`${copy.idPrefix}-label`}
              maxLength={FORM_FIELD_LABEL_MAX_LENGTH}
              value={label}
              onChange={(event) => {
                setLabel(event.target.value);
              }}
              placeholder={t(copy.labelPlaceholderKey)}
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor={`${copy.idPrefix}-type`}>{t('settings.tickets.fieldType')}</Label>
            <Select
              value={type}
              onValueChange={(value) => {
                const selected = fieldTypes.find((candidate) => candidate === value);
                if (selected !== undefined) setType(selected);
              }}
            >
              <SelectTrigger id={`${copy.idPrefix}-type`}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {fieldTypes.map((fieldType) => (
                  <SelectItem key={fieldType} value={fieldType}>{t(formFieldTypeLabelKey(fieldType))}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-2">
            <Label htmlFor={`${copy.idPrefix}-description`}>{t('settings.tickets.descriptionOptional')}</Label>
            <Input
              id={`${copy.idPrefix}-description`}
              maxLength={FORM_DESCRIPTION_MAX_LENGTH}
              value={description}
              onChange={(event) => {
                setDescription(event.target.value);
              }}
              placeholder={t(copy.descriptionPlaceholderKey)}
            />
          </div>

          <div className="flex items-center gap-2">
            <Switch id={`${copy.idPrefix}-required`} checked={required} onCheckedChange={setRequired} />
            <Label htmlFor={`${copy.idPrefix}-required`}>{t('settings.tickets.required')}</Label>
          </div>

          {copy.choosesSection && (
            <div className="space-y-2">
              <Label htmlFor={`${copy.idPrefix}-section`}>{t('settings.appealFormEditor.section')}</Label>
              <Select value={sectionId} onValueChange={setSectionId}>
                <SelectTrigger id={`${copy.idPrefix}-section`}>
                  <SelectValue placeholder={t('settings.appealFormEditor.selectSection')} />
                </SelectTrigger>
                <SelectContent>
                  {sections.map((section) => (
                    <SelectItem key={section.id} value={section.id}>{section.title}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          )}

          {choiceField && (
            <div className="space-y-2">
              <Label>{t('settings.tickets.options')}</Label>
              <div className="space-y-2">
                {options.map((option, index) => (
                  <div key={option.id} className="flex items-center gap-2">
                    <Input
                      value={option.value}
                      maxLength={FORM_OPTION_MAX_LENGTH}
                      aria-label={t('settings.tickets.optionN', { n: index + 1 })}
                      onChange={(event) => {
                        const value = event.target.value;
                        setOptions((current) => current.map((existing) => (existing.id === option.id ? { ...existing, value } : existing)));
                      }}
                    />
                    <IconAction
                      icon={X}
                      label={t('settings.tickets.removeOption', { n: index + 1 })}
                      destructive
                      onClick={() => {
                        setOptions((current) => current.filter((existing) => existing.id !== option.id));
                      }}
                    />
                  </div>
                ))}
                <div className="flex items-center gap-2">
                  <Input
                    value={newOption}
                    maxLength={FORM_OPTION_MAX_LENGTH}
                    aria-label={t('settings.tickets.addOption')}
                    onChange={(event) => {
                      setNewOption(event.target.value);
                    }}
                    placeholder={t('settings.tickets.addOptionPlaceholder')}
                    onKeyDown={(event) => {
                      if (event.key === 'Enter') {
                        event.preventDefault();
                        addOption();
                      }
                    }}
                  />
                  <IconAction icon={Plus} label={t('settings.tickets.addOption')} variant="secondary" className="h-10 w-10" onClick={addOption} lockedReason={optionProblem === null ? undefined : t(`settings.needs.${optionProblem}`)} />
                </div>
              </div>
            </div>
          )}

          {navigationRows.length > 0 && (
            <div className="space-y-3">
              <button
                type="button"
                onClick={() => {
                  setIsNavigationExpanded((expanded) => !expanded);
                }}
                className="flex items-center gap-2 hover:bg-muted/50 p-1 rounded -ml-1 transition-colors"
              >
                {isNavigationExpanded ? <ChevronDown className="h-4 w-4" /> : <ChevronRight className="h-4 w-4" />}
                <Label className="text-sm font-medium cursor-pointer">{t('settings.tickets.optionNavigationOptional')}</Label>
              </button>

              {isNavigationExpanded && (
                <div className="pl-6 space-y-3">
                  <p className="text-xs text-muted-foreground">{t(copy.navigationDescriptionKey)}</p>
                  {navigationRows.map((row) => (
                    <div key={row.key} className="flex items-center gap-3">
                      <div className="flex-1">
                        <Label className="text-sm font-medium">{row.label}</Label>
                      </div>
                      <div className="flex-1">
                        <Select value={row.target || NO_NAVIGATION} onValueChange={row.choose}>
                          <SelectTrigger aria-label={row.label}>
                            <SelectValue placeholder={t(copy.noNavigationKey)} />
                          </SelectTrigger>
                          <SelectContent>
                            <SelectItem value={NO_NAVIGATION}>{t(copy.noNavigationKey)}</SelectItem>
                            {navigableSections.map((section) => (
                              <SelectItem key={section.id} value={section.id}>{section.title}</SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>

        <DialogFooter>
          <Button variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
          <Button onClick={submit} disabled={!isFieldDraftComplete(draft)}>
            {field ? t(copy.updateKey) : t(copy.addKey)}
          </Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
