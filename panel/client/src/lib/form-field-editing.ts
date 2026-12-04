import type { TicketFormField, TicketFormFieldType } from '../types/forms.ts';

export type FormFieldType = TicketFormFieldType;

export type EditableFormField<Type extends FormFieldType> = Omit<TicketFormField, 'type'> & { type: Type };

export interface NavigableField {
  type: FormFieldType;
  optionSectionMapping?: Readonly<Record<string, string>> | undefined;
}

export interface FormFieldDraft<Type extends FormFieldType> {
  id: string;
  type: Type;
  label: string;
  description: string;
  required: boolean;
  options: readonly string[];
  order: number;
  sectionId: string;
  optionNavigation: Readonly<Record<string, string>>;
}

export const NO_NAVIGATION = '__none__';
export const CHECKED_VALUE = 'true';

const LEGACY_CHECKED_VALUE = 'checked';
export const CHECKBOX_VALUE_SEPARATOR = ',';
const CHOICE_FIELD_TYPES: readonly FormFieldType[] = ['dropdown', 'multiple_choice', 'checkboxes'];

export function hasChoices(type: FormFieldType): boolean {
  return CHOICE_FIELD_TYPES.includes(type);
}

export function normalizedOptions(values: readonly string[]): string[] {
  const options: string[] = [];
  for (const value of values) {
    const option = value.trim();
    if (option !== '' && !options.includes(option)) options.push(option);
  }
  return options;
}

function fitsFieldType(type: FormFieldType, option: string): boolean {
  return type !== 'checkboxes' || !option.includes(CHECKBOX_VALUE_SEPARATOR);
}

export function optionsAcceptable(type: FormFieldType, options: readonly string[]): boolean {
  return options.length > 0 && options.every((option) => fitsFieldType(type, option));
}

export function canAddOption(type: FormFieldType, options: readonly string[], candidate: string): boolean {
  const option = candidate.trim();
  return option !== '' && !normalizedOptions(options).includes(option) && fitsFieldType(type, option);
}

export function navigationChoiceValues(type: FormFieldType, options: readonly string[]): string[] {
  if (type === 'checkbox') return [CHECKED_VALUE];
  return hasChoices(type) ? normalizedOptions(options) : [];
}

export function navigationTargets(
  mapping: Readonly<Record<string, string>>,
  choiceValues: readonly string[],
): Record<string, string> | undefined {
  const entries = Object.entries(mapping).filter(([choice, sectionId]) =>
    choiceValues.includes(choice) && sectionId !== '' && sectionId !== NO_NAVIGATION);
  return entries.length > 0 ? Object.fromEntries(entries) : undefined;
}

export interface NavigableOption {
  value: string;
  section: string;
}

export function navigableOptions<Option extends NavigableOption>(options: readonly Option[]): Option[] {
  const seen = new Set<string>();
  return options.filter((option) => {
    const choice = option.value.trim();
    if (choice === '' || seen.has(choice)) return false;
    seen.add(choice);
    return true;
  });
}

export function optionNavigationOf(
  type: FormFieldType,
  options: readonly NavigableOption[],
  checkedTarget: string,
): Record<string, string> {
  if (type === 'checkbox') return { [CHECKED_VALUE]: checkedTarget };
  return Object.fromEntries(navigableOptions(options).map((option) => [option.value.trim(), option.section]));
}

export function isFieldDraftComplete(draft: FormFieldDraft<FormFieldType>): boolean {
  if (draft.label.trim() === '') return false;
  return !hasChoices(draft.type) || optionsAcceptable(draft.type, normalizedOptions(draft.options));
}

export function submittedFormField<Type extends FormFieldType>(draft: FormFieldDraft<Type>): EditableFormField<Type> {
  const options = normalizedOptions(draft.options);
  return {
    id: draft.id,
    type: draft.type,
    label: draft.label.trim(),
    description: draft.description.trim() || undefined,
    required: draft.required,
    options: hasChoices(draft.type) ? options : undefined,
    order: draft.order,
    sectionId: draft.sectionId || undefined,
    optionSectionMapping: navigationTargets(draft.optionNavigation, navigationChoiceValues(draft.type, options)),
  };
}

function checkedSection(mapping: Readonly<Record<string, string>>, value: string): string | undefined {
  const direct = mapping[value];
  if (direct !== undefined && direct !== '') return direct;
  return value === CHECKED_VALUE ? mapping[LEGACY_CHECKED_VALUE] : undefined;
}

export function checkedNavigationTarget(mapping: Readonly<Record<string, string>> | undefined): string {
  return mapping === undefined ? '' : checkedSection(mapping, CHECKED_VALUE) ?? '';
}

function sectionsFor(field: NavigableField, mapping: Readonly<Record<string, string>>, selected: readonly string[]): (string | undefined)[] {
  switch (field.type) {
    case 'dropdown':
    case 'multiple_choice':
    case 'checkboxes':
      return selected.map((value) => mapping[value]);
    case 'checkbox':
      return selected.map((value) => checkedSection(mapping, value));
    case 'text':
    case 'textarea':
    case 'file_upload':
    case 'description':
      return [];
  }
}

export function mappedSections(field: NavigableField, selected: readonly string[]): string[] {
  const mapping = field.optionSectionMapping;
  if (mapping === undefined) return [];
  return sectionsFor(field, mapping, selected).filter((sectionId): sectionId is string => sectionId !== undefined && sectionId !== '');
}

export function chosenValues(value: unknown): string[] {
  if (value === true) return [CHECKED_VALUE];
  if (typeof value === 'string') return value === '' ? [] : [value];
  return (Array.isArray(value) ? value : []).filter((option: unknown): option is string => typeof option === 'string' && option !== '');
}
