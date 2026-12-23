import type { FormField, FormSection, TicketForm, TicketFormSettings as TicketFormSettingsMessage } from '@proto/modl/v1/settings_pb.ts';
import { optionalField } from '@/lib/defined-fields';
import {
  TICKET_FORM_FIELD_TYPES,
  type TicketFormField,
  type TicketFormFieldType,
  type TicketFormSection,
  type TicketFormSettings,
  type TicketFormsConfiguration,
} from '@/types/forms';

export interface TicketFormsDocument extends TicketFormsConfiguration {
  player?: TicketFormSettings;
  chat?: TicketFormSettings;
}

export type PublishedTicketForms = Partial<Record<keyof TicketFormsDocument, TicketFormSettings>>;

function toTicketFormFieldType(type: string): TicketFormFieldType {
  return TICKET_FORM_FIELD_TYPES.find((candidate) => candidate === type) ?? 'text';
}

function toTicketFormField(field: FormField): TicketFormField {
  return {
    id: field.id,
    type: toTicketFormFieldType(field.type),
    label: field.label,
    description: field.description,
    required: field.required,
    options: [...field.options],
    order: field.order,
    sectionId: field.sectionId,
    goToSection: field.goToSection,
    optionSectionMapping: { ...field.optionSectionMapping },
  };
}

function toTicketFormSection(section: FormSection): TicketFormSection {
  return {
    id: section.id,
    title: section.title,
    description: section.description,
    order: section.order,
    showIfFieldId: section.showIfFieldId,
    showIfValue: section.showIfValue,
    showIfValues: [...section.showIfValues],
    hideByDefault: section.hideByDefault,
  };
}

function toTicketFormSettings(form: TicketForm | undefined): TicketFormSettings {
  return {
    requireEmail: form?.requireEmail ?? false,
    requireEmailAuth: form?.requireEmailAuth ?? false,
    allowEmailNotifications: form?.allowEmailNotifications ?? false,
    fields: form?.fields.map(toTicketFormField) ?? [],
    sections: form?.sections.map(toTicketFormSection) ?? [],
  };
}

function toOptionalTicketFormSettings(form: TicketForm | undefined): TicketFormSettings | undefined {
  return form === undefined ? undefined : toTicketFormSettings(form);
}

export function toTicketFormsDocument(settings: TicketFormSettingsMessage | null): TicketFormsDocument {
  return {
    bug: toTicketFormSettings(settings?.bug),
    support: toTicketFormSettings(settings?.support),
    application: toTicketFormSettings(settings?.application),
    ...optionalField('player', toOptionalTicketFormSettings(settings?.player)),
    ...optionalField('chat', toOptionalTicketFormSettings(settings?.chat)),
  };
}

export function toPublishedTicketForms(settings: TicketFormSettingsMessage | undefined): PublishedTicketForms {
  return {
    ...optionalField('bug', toOptionalTicketFormSettings(settings?.bug)),
    ...optionalField('support', toOptionalTicketFormSettings(settings?.support)),
    ...optionalField('application', toOptionalTicketFormSettings(settings?.application)),
    ...optionalField('player', toOptionalTicketFormSettings(settings?.player)),
    ...optionalField('chat', toOptionalTicketFormSettings(settings?.chat)),
  };
}
