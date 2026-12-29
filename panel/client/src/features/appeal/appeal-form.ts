import { z } from '@/lib/zod.ts';
import type { JsonObject, JsonValue } from '@bufbuild/protobuf';
import { APPEAL_FORM_FIELD_TYPES, type AppealFormField, type AppealFormSection, type AppealFormSettings } from '@/features/form/forms.ts';
import { appealFormFieldSchema, appealFormSectionSchema, validEntries } from '@/features/form/form-definition.ts';
import { CHECKED_VALUE, chosenValues } from '@/features/form/form-field-editing.ts';
import { joinedCheckboxValues, visibleFormFields, visibleFormSections } from '@/features/form/form-visibility.ts';

const appealFieldFileSchema = z.object({
  id: z.string(),
  url: z.string(),
  key: z.string(),
  fileName: z.string(),
  fileType: z.string(),
  fileSize: z.number(),
});

export type AppealFieldFile = z.infer<typeof appealFieldFileSchema>;

export type AppealFieldValue = string | boolean | string[] | AppealFieldFile[];

export type AppealFormValues = Record<string, AppealFieldValue | undefined> & {
  banId: string;
  email?: string | undefined;
};

export type AppealFieldSchema = z.ZodType<AppealFieldValue | undefined, AppealFieldValue | undefined>;

const hiddenAnswerSchema: AppealFieldSchema = z.union([
  z.string(),
  z.boolean(),
  z.array(z.string()),
  z.array(appealFieldFileSchema),
]).optional();

const appealFieldEntrySchema = appealFormFieldSchema(APPEAL_FORM_FIELD_TYPES);

const receivedAppealFormSchema = z.object({
  fields: z.unknown(),
  sections: z.unknown(),
});

export function parseAppealFormSettings(received: unknown): AppealFormSettings {
  const form = receivedAppealFormSchema.safeParse(received).data;
  return {
    fields: validEntries<AppealFormField>(appealFieldEntrySchema, form?.fields),
    sections: validEntries<AppealFormSection>(appealFormSectionSchema, form?.sections),
  };
}

export const FALLBACK_REASON_FIELD_ID = 'reason';
export const OCTET_STREAM = 'application/octet-stream';

const UNCHECKED_VALUE = 'false';
const APPEAL_SYSTEM_FIELD_IDS: ReadonlySet<string> = new Set(['banId', 'email']);

export type AppealAnswers = Readonly<Record<string, unknown>>;

export interface AppealSubmission {
  additionalData: JsonObject;
  attachments: JsonObject[];
  fieldLabels: Record<string, string>;
}

const TEXTAREA_MIN_LENGTH = 10;
const FALLBACK_REASON_MIN_LENGTH = 20;

export interface AppealValidationMessages {
  readonly required: (label: string) => string;
  readonly tooShort: (label: string, count: number) => string;
  readonly mustBeChecked: (label: string) => string;
  readonly selectAtLeastOne: (label: string) => string;
  readonly explanationTooShort: (count: number) => string;
}

function requiredText(minLength: number, error: string): AppealFieldSchema {
  return z.string().refine((value) => value.trim().length >= minLength, { error });
}

function textSchema(field: AppealFormField, minLength: number, error: string): AppealFieldSchema {
  return field.required ? requiredText(minLength, error) : z.string().optional();
}

function appealFieldSchema(field: AppealFormField, messages: AppealValidationMessages): AppealFieldSchema {
  switch (field.type) {
    case 'text':
    case 'dropdown':
    case 'multiple_choice':
      return textSchema(field, 1, messages.required(field.label));
    case 'textarea':
      return textSchema(field, TEXTAREA_MIN_LENGTH, messages.tooShort(field.label, TEXTAREA_MIN_LENGTH));
    case 'checkbox':
      return field.required
        ? z.boolean().refine((checked) => checked, { error: messages.mustBeChecked(field.label) })
        : z.boolean().optional();
    case 'checkboxes':
      return field.required
        ? z.array(z.string()).min(1, { error: messages.selectAtLeastOne(field.label) })
        : z.array(z.string()).optional();
    case 'file_upload':
      return field.required
        ? z.union([
            z.array(appealFieldFileSchema).min(1, { error: messages.required(field.label) }),
            z.string().min(1, { error: messages.required(field.label) }),
          ])
        : z.union([z.array(appealFieldFileSchema), z.string()]).optional();
  }
}

function appealFieldDefault(field: AppealFormField): AppealFieldValue {
  switch (field.type) {
    case 'checkbox':
      return false;
    case 'checkboxes':
      return [];
    case 'text':
    case 'textarea':
    case 'dropdown':
    case 'multiple_choice':
    case 'file_upload':
      return '';
  }
}

export function appealFieldText(value: unknown): string | undefined {
  if (value === undefined) return undefined;
  if (typeof value === 'string') return value;
  if (typeof value === 'boolean') return value ? CHECKED_VALUE : UNCHECKED_VALUE;
  return joinedCheckboxValues(chosenValues(value));
}

function answerText(values: AppealAnswers): (fieldId: string) => string | undefined {
  return (fieldId) => appealFieldText(values[fieldId]);
}

export function visibleAppealSections(form: AppealFormSettings, values: AppealAnswers): ReadonlySet<string> {
  return visibleFormSections(form, answerText(values));
}

export function visibleAppealFields(form: AppealFormSettings, values: AppealAnswers): AppealFormField[] {
  return visibleFormFields(form, answerText(values));
}

export function appealFieldSchemas(
  form: AppealFormSettings,
  values: AppealAnswers,
  messages: AppealValidationMessages,
): Record<string, AppealFieldSchema> {
  if (form.fields.length === 0) {
    return {
      [FALLBACK_REASON_FIELD_ID]: requiredText(FALLBACK_REASON_MIN_LENGTH, messages.explanationTooShort(FALLBACK_REASON_MIN_LENGTH)),
    };
  }
  const visibleIds = new Set(visibleAppealFields(form, values).map((field) => field.id));
  return Object.fromEntries(form.fields.map((field) => [
    field.id,
    visibleIds.has(field.id) ? appealFieldSchema(field, messages) : hiddenAnswerSchema,
  ]));
}

export function lastPathSegment(url: string): string {
  return url.split('/').pop() || 'file';
}

function fileFieldAttachment(file: string | AppealFieldFile): JsonObject[] {
  if (typeof file === 'string') {
    return file.trim() ? [{ url: file, fileName: lastPathSegment(file), fileType: OCTET_STREAM }] : [];
  }
  if (!file.url) return [];
  return [{
    url: file.url,
    fileName: file.fileName || lastPathSegment(file.url),
    fileType: file.fileType || OCTET_STREAM,
    fileSize: file.fileSize,
  }];
}

function fileFieldAttachments(value: AppealFieldValue | undefined): JsonObject[] {
  const files: (string | AppealFieldFile)[] = typeof value === 'string' ? [value] : uploadedFiles(value);
  return files.flatMap(fileFieldAttachment);
}

function answerJson(value: AppealFieldValue | undefined): JsonValue | undefined {
  if (value === undefined || value === '') return undefined;
  if (typeof value === 'string' || typeof value === 'boolean') return value;
  const options = selectedOptions(value);
  return options.length > 0 ? options : undefined;
}

function fallbackReasonField(label: string): AppealFormField {
  return { id: FALLBACK_REASON_FIELD_ID, type: 'textarea', label, required: true, order: 0 };
}

export function appealSubmission(form: AppealFormSettings, values: AppealFormValues, fallbackReasonLabel: string): AppealSubmission {
  const submission: AppealSubmission = { additionalData: {}, attachments: [], fieldLabels: {} };
  const fields = form.fields.length === 0 ? [fallbackReasonField(fallbackReasonLabel)] : visibleAppealFields(form, values);
  for (const field of fields) {
    if (APPEAL_SYSTEM_FIELD_IDS.has(field.id)) continue;
    const value = values[field.id];
    if (field.type === 'file_upload') {
      submission.attachments.push(...fileFieldAttachments(value));
      continue;
    }
    const answer = answerJson(value);
    if (answer === undefined) continue;
    submission.additionalData[field.id] = answer;
    if (field.label !== '') submission.fieldLabels[field.id] = field.label;
  }
  return submission;
}

export function appealFieldDefaults(fields: readonly AppealFormField[]): Record<string, AppealFieldValue> {
  if (fields.length === 0) {
    return { [FALLBACK_REASON_FIELD_ID]: '' };
  }
  return Object.fromEntries(fields.map((field) => [field.id, appealFieldDefault(field)]));
}

export function textValue(value: AppealFieldValue | undefined): string {
  return typeof value === 'string' ? value : '';
}

export function selectedOptions(value: AppealFieldValue | undefined): string[] {
  return Array.isArray(value) ? value.filter((option): option is string => typeof option === 'string') : [];
}

export function uploadedFiles(value: AppealFieldValue | undefined): AppealFieldFile[] {
  return Array.isArray(value) ? value.filter((file): file is AppealFieldFile => typeof file !== 'string') : [];
}
