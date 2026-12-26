import { FormFieldSchema, FormSectionSchema } from '@proto/modl/v1/settings_pb.ts';
import { maxItemLengthOf, maxLengthOf } from '../lib/proto-bounds.ts';

export const FORM_FIELD_LABEL_MAX_LENGTH = maxLengthOf(FormFieldSchema.field.label);
export const FORM_DESCRIPTION_MAX_LENGTH = maxLengthOf(FormFieldSchema.field.description);
export const FORM_OPTION_MAX_LENGTH = maxItemLengthOf(FormFieldSchema.field.options);
export const FORM_SECTION_TITLE_MAX_LENGTH = maxLengthOf(FormSectionSchema.field.title);

export const APPEAL_FORM_FIELD_TYPES = [
  'text', 'textarea', 'dropdown', 'multiple_choice', 'checkbox', 'checkboxes', 'file_upload',
] as const;

export const TICKET_FORM_FIELD_TYPES = [...APPEAL_FORM_FIELD_TYPES, 'description'] as const;

export type AppealFormFieldType = (typeof APPEAL_FORM_FIELD_TYPES)[number];

export type TicketFormFieldType = (typeof TICKET_FORM_FIELD_TYPES)[number];

export interface FormFieldShape<Type extends TicketFormFieldType> {
  id: string;
  type: Type;
  label: string;
  description?: string | undefined;
  required: boolean;
  options?: string[] | undefined;
  order: number;
  sectionId?: string | undefined;
  optionSectionMapping?: Record<string, string> | undefined;
}

export type AppealFormField = FormFieldShape<AppealFormFieldType>;

export interface FormSection {
  id: string;
  title: string;
  description?: string | undefined;
  order: number;
  hideByDefault?: boolean | undefined;
}

export type AppealFormSection = FormSection;

export interface AppealFormSettings {
  fields: AppealFormField[];
  sections: AppealFormSection[];
}

export type TicketFormField = FormFieldShape<TicketFormFieldType>;

export interface TicketFormSection extends FormSection {
  showIfFieldId?: string | undefined;
  showIfValue?: string | undefined;
  showIfValues?: string[] | undefined;
}

export interface TicketFormSettings {
  requireEmail?: boolean;
  requireEmailAuth?: boolean;
  allowEmailNotifications?: boolean;
  fields: TicketFormField[];
  sections: TicketFormSection[];
}

export interface TicketFormsConfiguration {
  bug: TicketFormSettings;
  support: TicketFormSettings;
  application: TicketFormSettings;
}

export type TicketFormType = keyof TicketFormsConfiguration;

export const TICKET_FORM_TYPES: readonly TicketFormType[] = ['bug', 'support', 'application'];
