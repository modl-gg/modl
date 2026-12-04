import { z } from './zod.ts';
import { TICKET_FORM_FIELD_TYPES, type TicketFormField, type TicketFormSection, type TicketFormSettings } from '../types/forms.ts';
import { byOrder, formFieldSchema, formSectionSchema, validEntries } from './form-definition.ts';
import { isFieldVisible, visibleFormSections } from './form-visibility.ts';
import { optionalField } from './defined-fields.ts';
import type { TicketAttachmentInput } from './ticket-attachments.ts';
import { isValidEmail, normalizeEmail } from '../utils/email-validation.ts';
import { isEmailAuthSelected, type TicketEmailPolicy } from '../utils/ticket-email-policy.ts';

export const EMAIL_FIELD_ID = 'email';
export const EMAIL_AUTH_FIELD_ID = 'emailAuthEnabled';

export type TicketFormData = Readonly<Record<string, string>>;
export type TicketPendingFiles = Readonly<Record<string, readonly File[]>>;

export interface TicketFormFileAttachment {
  url: string;
  key: string;
  fileName: string;
  fileType: string;
  fileSize: number;
  fieldId: string;
  fieldLabel: string;
}

export type TicketFormUploader = (file: File, field: TicketFormField) => Promise<{ url: string; key: string }>;

const optionalFlag = z.boolean().optional().catch(undefined);

const ticketFormFieldSchema = formFieldSchema(TICKET_FORM_FIELD_TYPES);

const receivedTicketFormSchema = z.object({
  fields: z.array(z.unknown()),
  sections: z.array(z.unknown()).catch([]),
  requireEmail: optionalFlag,
  requireEmailAuth: optionalFlag,
  allowEmailNotifications: optionalFlag,
});

const ticketFormsSchema = z.record(z.string(), z.unknown());

function parseTicketFormSettings(value: unknown): TicketFormSettings | null {
  const form = receivedTicketFormSchema.safeParse(value);
  if (!form.success) return null;
  return {
    ...optionalField('requireEmail', form.data.requireEmail),
    ...optionalField('requireEmailAuth', form.data.requireEmailAuth),
    ...optionalField('allowEmailNotifications', form.data.allowEmailNotifications),
    fields: validEntries<TicketFormField>(ticketFormFieldSchema, form.data.fields),
    sections: validEntries<TicketFormSection>(formSectionSchema, form.data.sections),
  };
}

export function isApplicationTicketType(ticketType: string): boolean {
  const normalized = ticketType.toLowerCase();
  return normalized === 'staff' || normalized === 'application';
}

export function ticketFormFor(ticketForms: unknown, ticketType: string): TicketFormSettings | null {
  const forms = ticketFormsSchema.safeParse(ticketForms).data ?? {};
  const candidates = [
    forms[ticketType.toLowerCase()],
    forms[ticketType],
    isApplicationTicketType(ticketType) ? forms['application'] : undefined,
  ];
  for (const candidate of candidates) {
    const form = parseTicketFormSettings(candidate);
    if (form !== null) return form;
  }
  return null;
}

function sameSection(first: TicketFormField, second: TicketFormField): boolean {
  return (first.sectionId ?? '') === (second.sectionId ?? '');
}

export function insertFieldAtOrder(fields: readonly TicketFormField[], inserted: TicketFormField): TicketFormField[] {
  const shifted = fields.map((field) =>
    sameSection(field, inserted) && field.order >= inserted.order ? { ...field, order: field.order + 1 } : field);
  return byOrder([inserted, ...shifted]);
}

export function visibleTicketSections(
  form: TicketFormSettings,
  formData: TicketFormData,
): ReadonlySet<string> {
  return visibleFormSections(form, (fieldId) => formData[fieldId]);
}

export function firstMissingRequiredField(
  fields: readonly TicketFormField[],
  visibleSections: ReadonlySet<string>,
  formData: TicketFormData,
): TicketFormField | undefined {
  return fields.find((field) =>
    field.type !== 'description'
    && field.required
    && isFieldVisible(field, visibleSections)
    && (formData[field.id] ?? '').trim() === '');
}

export function ticketFormSubmission(
  fields: readonly TicketFormField[],
  formData: TicketFormData,
  visibleSections: ReadonlySet<string>,
) {
  const fieldsById = new Map(fields.map((field) => [field.id, field]));
  const values: Record<string, string> = {};
  const fieldLabels: Record<string, string> = {};
  for (const [fieldId, value] of Object.entries(formData)) {
    const field = fieldsById.get(fieldId);
    if (field?.type === 'file_upload') continue;
    if (field !== undefined && !isFieldVisible(field, visibleSections)) continue;
    values[fieldId] = value;
    if (field?.label) fieldLabels[fieldId] = field.label;
  }
  return { formData: values, fieldLabels };
}

export function visibleFileUploadFields(
  fields: readonly TicketFormField[],
  visibleSections: ReadonlySet<string>,
): TicketFormField[] {
  return fields.filter((field) => field.type === 'file_upload' && isFieldVisible(field, visibleSections));
}

export function hiddenPendingFileCount(pendingFiles: TicketPendingFiles, uploadFields: readonly TicketFormField[]): number {
  const visibleIds = new Set(uploadFields.map((field) => field.id));
  return Object.entries(pendingFiles)
    .filter(([fieldId]) => !visibleIds.has(fieldId))
    .reduce((count, [, files]) => count + files.length, 0);
}

export async function uploadTicketFormFiles(
  uploadFields: readonly TicketFormField[],
  pendingFiles: TicketPendingFiles,
  upload: TicketFormUploader,
): Promise<TicketFormFileAttachment[]> {
  const attachments: TicketFormFileAttachment[] = [];
  for (const field of uploadFields) {
    for (const file of pendingFiles[field.id] ?? []) {
      const result = await upload(file, field);
      attachments.push({
        url: result.url,
        key: result.key,
        fileName: file.name,
        fileType: file.type || 'application/octet-stream',
        fileSize: file.size,
        fieldId: field.id,
        fieldLabel: field.label,
      });
    }
  }
  return attachments;
}

export type TicketFormValidation =
  | { kind: 'valid'; visibleSections: ReadonlySet<string>; email: string | null; emailAuthSelected: boolean }
  | { kind: 'missingField'; field: TicketFormField }
  | { kind: 'invalidEmail' }
  | { kind: 'emailAuthNeedsEmail' };

export function validateTicketForm(
  form: TicketFormSettings,
  formData: TicketFormData,
  emailPolicy: TicketEmailPolicy,
  emailField: TicketFormField,
): TicketFormValidation {
  const visibleSections = visibleTicketSections(form, formData);
  const fieldsToValidate = emailPolicy.showEmailField ? [emailField, ...form.fields] : form.fields;
  const missingField = firstMissingRequiredField(fieldsToValidate, visibleSections, formData);
  if (missingField !== undefined) return { kind: 'missingField', field: missingField };

  const email = emailPolicy.showEmailField ? normalizeEmail(formData[emailField.id] ?? '') : null;
  const emailAuthSelected = isEmailAuthSelected(emailPolicy, formData[EMAIL_AUTH_FIELD_ID] === 'true');
  if (emailPolicy.emailRequired && !isValidEmail(email)) return { kind: 'invalidEmail' };
  if (emailAuthSelected && !isValidEmail(email)) return { kind: 'emailAuthNeedsEmail' };
  return { kind: 'valid', visibleSections, email, emailAuthSelected };
}

export const EMAIL_FIELD_ORDER = 1;

export function ticketEmailField(label: string, description: string, required: boolean): TicketFormField {
  return { id: EMAIL_FIELD_ID, type: 'text', label, description, required, order: EMAIL_FIELD_ORDER };
}

export function ticketFormFileAttachmentJson(attachment: TicketFormFileAttachment): TicketAttachmentInput {
  return {
    url: attachment.url,
    key: attachment.key,
    fileName: attachment.fileName,
    fileType: attachment.fileType,
    fileSize: attachment.fileSize,
    fieldId: attachment.fieldId,
    fieldLabel: attachment.fieldLabel,
  };
}

export interface TicketValidationProblem {
  titleKey: string;
  descriptionKey: string;
  values?: Readonly<Record<string, string>>;
}

export function ticketValidationProblem(validation: TicketFormValidation): TicketValidationProblem | null {
  switch (validation.kind) {
    case 'missingField':
      return {
        titleKey: 'submitTicket.requiredFieldMissing',
        descriptionKey: 'submitTicket.requiredFieldMissingDesc',
        values: { label: validation.field.label },
      };
    case 'invalidEmail':
      return { titleKey: 'submitTicket.invalidEmail', descriptionKey: 'submitTicket.invalidEmailDesc' };
    case 'emailAuthNeedsEmail':
      return { titleKey: 'submitTicket.emailAuthRequiresEmail', descriptionKey: 'submitTicket.emailAuthRequiresEmailDesc' };
    case 'valid':
      return null;
  }
}

export function fieldsWithEmail(form: TicketFormSettings, emailPolicy: TicketEmailPolicy, emailField: TicketFormField): TicketFormField[] {
  return emailPolicy.showEmailField ? insertFieldAtOrder(form.fields, emailField) : form.fields;
}

export interface PreparedTicketSubmission {
  formData: Record<string, string>;
  fieldLabels: Record<string, string>;
  attachments: TicketAttachmentInput[];
  hiddenExcludedFiles: number;
}

export async function prepareTicketSubmission(
  form: TicketFormSettings,
  formData: TicketFormData,
  visibleSections: ReadonlySet<string>,
  pendingFiles: TicketPendingFiles,
  upload: TicketFormUploader,
): Promise<PreparedTicketSubmission> {
  const submission = ticketFormSubmission(form.fields, formData, visibleSections);
  const uploadFields = visibleFileUploadFields(form.fields, visibleSections);
  const attachments = await uploadTicketFormFiles(uploadFields, pendingFiles, upload);
  return {
    ...submission,
    attachments: attachments.map(ticketFormFileAttachmentJson),
    hiddenExcludedFiles: hiddenPendingFileCount(pendingFiles, uploadFields),
  };
}
