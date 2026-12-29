import type { TicketFormField, TicketFormSettings } from '@/features/form/forms.ts';
import type { PublishedTicketForms } from '../ticket-forms.ts';
import { byOrder } from '@/features/form/form-definition.ts';
import { isFieldVisible, visibleFormSections } from '@/features/form/form-visibility.ts';
import { ticketCategoryOfName, type TicketCategory } from '../ticket-categories.ts';
import type { TicketAttachmentInput } from '../messages/ticket-attachments.ts';
import { isValidEmail, normalizeEmail } from './email-validation.ts';
import { isEmailAuthSelected, type TicketEmailPolicy } from './ticket-email-policy.ts';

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

const PUBLISHED_FORM_CATEGORIES = ['bug', 'support', 'application', 'player', 'chat'] as const satisfies readonly (keyof PublishedTicketForms & TicketCategory)[];

export function ticketFormFor(ticketForms: PublishedTicketForms | undefined, ticketType: string): TicketFormSettings | null {
  if (ticketForms === undefined) return null;
  const category = ticketCategoryOfName(ticketType);
  const published = PUBLISHED_FORM_CATEGORIES.find((candidate) => candidate === category);
  return published === undefined ? null : ticketForms[published] ?? null;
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

function drawnFields(form: TicketFormSettings, visibleSections: ReadonlySet<string>): TicketFormField[] {
  return [
    ...byOrder(form.fields.filter((field) => !field.sectionId)),
    ...byOrder(form.sections)
      .filter((section) => visibleSections.has(section.id))
      .flatMap((section) => byOrder(form.fields.filter((field) => field.sectionId === section.id))),
  ];
}

export function ticketFormSubmission(
  form: TicketFormSettings,
  formData: TicketFormData,
  visibleSections: ReadonlySet<string>,
) {
  const values: Record<string, string> = {};
  const fieldLabels: Record<string, string> = {};
  for (const field of drawnFields(form, visibleSections)) {
    const value = formData[field.id] ?? '';
    if (field.type === 'description' || field.type === 'file_upload' || value.trim() === '') continue;
    values[field.id] = value;
    if (field.label) fieldLabels[field.id] = field.label;
  }
  return { formData: values, fieldLabels };
}

export function visibleFileUploadFields(
  fields: readonly TicketFormField[],
  visibleSections: ReadonlySet<string>,
): TicketFormField[] {
  return fields.filter((field) => field.type === 'file_upload' && isFieldVisible(field, visibleSections));
}

export function hiddenPendingFileCount(
  fields: readonly TicketFormField[],
  pendingFiles: TicketPendingFiles,
  visibleSections: ReadonlySet<string>,
): number {
  return fields
    .filter((field) => field.type === 'file_upload' && !isFieldVisible(field, visibleSections))
    .reduce((count, field) => count + (pendingFiles[field.id]?.length ?? 0), 0);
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
  const submission = ticketFormSubmission(form, formData, visibleSections);
  const uploadFields = visibleFileUploadFields(form.fields, visibleSections);
  const attachments = await uploadTicketFormFiles(uploadFields, pendingFiles, upload);
  return {
    ...submission,
    attachments: attachments.map(ticketFormFileAttachmentJson),
    hiddenExcludedFiles: hiddenPendingFileCount(form.fields, pendingFiles, visibleSections),
  };
}
