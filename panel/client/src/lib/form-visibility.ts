import { CHECKBOX_VALUE_SEPARATOR, mappedSections, type NavigableField } from './form-field-editing.ts';

export interface ConditionalSection {
  id: string;
  showIfFieldId?: string | undefined;
  showIfValue?: string | undefined;
  showIfValues?: readonly string[] | undefined;
  hideByDefault?: boolean | undefined;
}

export interface SectionedField extends NavigableField {
  id: string;
  sectionId?: string | undefined;
}

export interface SectionedForm<Field extends SectionedField> {
  fields: readonly Field[];
  sections: readonly ConditionalSection[];
}

export type FormAnswerText = (fieldId: string) => string | undefined;

export function selectedCheckboxValues(value: string | undefined): string[] {
  return (value ?? '').split(CHECKBOX_VALUE_SEPARATOR).map((option) => option.trim()).filter((option) => option !== '');
}

export function joinedCheckboxValues(values: readonly string[]): string {
  return values.join(CHECKBOX_VALUE_SEPARATOR);
}

function selectedValues(field: SectionedField, answer: string): string[] {
  if (field.type === 'checkboxes') return selectedCheckboxValues(answer);
  return answer === '' ? [] : [answer];
}

function isConditionalSectionShown(section: ConditionalSection, answerText: FormAnswerText): boolean {
  if (section.showIfFieldId === undefined || section.showIfFieldId === '') return false;
  const triggerValue = answerText(section.showIfFieldId);
  if (triggerValue === undefined) return false;
  const matchesValue = section.showIfValue !== undefined && section.showIfValue !== '' && triggerValue === section.showIfValue;
  return matchesValue || (section.showIfValues?.includes(triggerValue) ?? false);
}

export function visibleFormSections<Field extends SectionedField>(
  form: SectionedForm<Field>,
  answerText: FormAnswerText,
): ReadonlySet<string> {
  const visible = new Set<string>();
  for (const section of form.sections) {
    const unconditional = !section.showIfFieldId && section.hideByDefault !== true;
    if (unconditional || isConditionalSectionShown(section, answerText)) {
      visible.add(section.id);
    }
  }
  for (const field of form.fields) {
    for (const sectionId of mappedSections(field, selectedValues(field, answerText(field.id) ?? ''))) {
      visible.add(sectionId);
    }
  }
  return visible;
}

export function isFieldVisible(field: SectionedField, visibleSections: ReadonlySet<string>): boolean {
  return !field.sectionId || visibleSections.has(field.sectionId);
}

export function visibleFormFields<Field extends SectionedField>(
  form: SectionedForm<Field>,
  answerText: FormAnswerText,
): Field[] {
  const visibleSections = visibleFormSections(form, answerText);
  return form.fields.filter((field) => isFieldVisible(field, visibleSections));
}
