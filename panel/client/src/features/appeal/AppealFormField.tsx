import type { UseFormReturn } from 'react-hook-form';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import { useTranslation } from 'react-i18next';
import MediaUpload from '@/features/media/MediaUpload';
import { RequiredMarker } from '@/components/ui/RequiredMarker';
import { TicketFileIcon } from '@/features/ticket/messages/TicketFileIcon';
import { Checkbox } from '@/components/ui/Checkbox';
import { FormControl, FormDescription, FormField, FormItem, FormLabel, FormMessage } from '@/components/ui/Form';
import { Input } from '@/components/ui/Input';
import { RadioGroup, RadioGroupItem } from '@/components/ui/RadioGroup';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { Textarea } from '@/components/ui/Textarea';
import {
  OCTET_STREAM,
  lastPathSegment,
  selectedOptions,
  textValue,
  uploadedFiles,
  type AppealFieldFile,
  type AppealFieldValue,
  type AppealFormValues,
} from '@/features/appeal/appeal-form';
import type { AppealFormField as AppealFormFieldDefinition } from '@/features/form/forms';

const MAX_FILES_PER_FIELD = 5;

interface AppealFormFieldProps {
  readonly form: UseFormReturn<AppealFormValues, unknown>;
  readonly field: AppealFormFieldDefinition;
  readonly onUploadingChange: (fieldId: string, uploading: boolean) => void;
}

function FieldLabel({ field }: { field: AppealFormFieldDefinition }) {
  return (
    <FormLabel>
      {field.label}
      <RequiredMarker required={field.required} />
    </FormLabel>
  );
}

function FieldDescription({ field }: { field: AppealFormFieldDefinition }) {
  return field.description ? <FormDescription>{field.description}</FormDescription> : null;
}

interface UploadedFilesProps {
  readonly fieldId: string;
  readonly value: AppealFieldValue | undefined;
  readonly latestFiles: () => readonly AppealFieldFile[];
  readonly onChange: (files: AppealFieldFile[]) => void;
  readonly onUploadingChange: (uploading: boolean) => void;
}

function UploadedFiles({ fieldId, value, latestFiles, onChange, onUploadingChange }: UploadedFilesProps) {
  const { t } = useTranslation();
  const files = uploadedFiles(value);

  const add = (result: { url: string; key: string }, file?: File) => {
    onChange([...latestFiles(), {
      id: result.key,
      url: result.url,
      key: result.key,
      fileName: file?.name || lastPathSegment(result.url),
      fileType: file?.type || OCTET_STREAM,
      fileSize: file?.size ?? 0,
    }]);
  };

  return (
    <>
      <MediaUpload
        uploadType="appeal"
        attachedCount={files.length}
        onUploadComplete={add}
        onUploadingChange={onUploadingChange}
        metadata={{ entityId: 'new', fieldId }}
        variant="compact"
        maxFiles={MAX_FILES_PER_FIELD}
      />

      {files.length > 0 && (
        <div className="mt-2 space-y-1">
          <div className="text-sm font-medium text-muted-foreground">{t('appeals.uploadedFiles')}</div>
          {files.map((file) => (
            <div key={file.id} className="flex items-center justify-between p-2 bg-muted/50 rounded border">
              <div className="flex items-center gap-2">
                <TicketFileIcon fileType={file.fileType} />
                <span className="text-sm">{file.fileName}</span>
              </div>
              <button
                type="button"
                onClick={() => { onChange(latestFiles().filter(({ id }) => id !== file.id)); }}
                className="text-destructive-text hover:text-destructive-text/80 text-sm"
              >
                {t('appeals.remove')}
              </button>
            </div>
          ))}
        </div>
      )}
    </>
  );
}

export function AppealFormField({ form, field, onUploadingChange }: AppealFormFieldProps) {
  const { t } = useTranslation();

  switch (field.type) {
    case 'text':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => (
            <FormItem data-modl="form-field">
              <FieldLabel field={field} />
              <FormControl>
                <Input {...input} maxLength={MESSAGE_MAX_LENGTH} value={textValue(input.value)} aria-required={field.required} />
              </FormControl>
              <FieldDescription field={field} />
              <FormMessage />
            </FormItem>
          )}
        />
      );

    case 'textarea':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => (
            <FormItem data-modl="form-field">
              <FieldLabel field={field} />
              <FormControl>
                <Textarea {...input} maxLength={MESSAGE_MAX_LENGTH} value={textValue(input.value)} aria-required={field.required} className="min-h-[100px]" />
              </FormControl>
              <FieldDescription field={field} />
              <FormMessage />
            </FormItem>
          )}
        />
      );

    case 'checkbox':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => (
            <FormItem data-modl="form-field" className="flex flex-row items-start gap-2 space-y-0">
              <FormControl>
                <Checkbox checked={input.value === true} onCheckedChange={input.onChange} aria-required={field.required} />
              </FormControl>
              <div className="space-y-1 leading-none">
                <FieldLabel field={field} />
                <FieldDescription field={field} />
              </div>
              <FormMessage />
            </FormItem>
          )}
        />
      );

    case 'dropdown':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => (
            <FormItem data-modl="form-field">
              <FieldLabel field={field} />
              <Select value={textValue(input.value)} onValueChange={input.onChange}>
                <FormControl>
                  <SelectTrigger aria-required={field.required}>
                    <SelectValue placeholder={t('appeals.selectAnOption')} />
                  </SelectTrigger>
                </FormControl>
                <SelectContent>
                  {field.options?.map((option) => (
                    <SelectItem key={option} value={option}>{option}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
              <FieldDescription field={field} />
              <FormMessage />
            </FormItem>
          )}
        />
      );

    case 'multiple_choice':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => (
            <FormItem data-modl="form-field" className="space-y-3">
              <FieldLabel field={field} />
              <FormControl>
                <RadioGroup value={textValue(input.value)} onValueChange={input.onChange} aria-label={field.label} aria-required={field.required}>
                  {field.options?.map((option) => (
                    <FormItem key={option} className="flex items-center gap-2 space-y-0">
                      <FormControl>
                        <RadioGroupItem value={option} />
                      </FormControl>
                      <FormLabel className="font-normal">{option}</FormLabel>
                    </FormItem>
                  ))}
                </RadioGroup>
              </FormControl>
              <FieldDescription field={field} />
              <FormMessage />
            </FormItem>
          )}
        />
      );

    case 'checkboxes':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => {
            const selected = selectedOptions(input.value);
            return (
              <FormItem data-modl="form-field" role="group" aria-label={field.label}>
                <div className="mb-2">
                  <FieldLabel field={field} />
                  <FieldDescription field={field} />
                </div>
                {field.options?.map((option) => (
                  <FormItem key={option} className="flex flex-row items-center gap-2 space-y-0 mb-2">
                    <FormControl>
                      <Checkbox
                        checked={selected.includes(option)}
                        onCheckedChange={(checked) => {
                          input.onChange(checked === true ? [...selected, option] : selected.filter((value) => value !== option));
                        }}
                      />
                    </FormControl>
                    <FormLabel className="font-normal">{option}</FormLabel>
                  </FormItem>
                ))}
                <FormMessage />
              </FormItem>
            );
          }}
        />
      );

    case 'file_upload':
      return (
        <FormField
          control={form.control}
          name={field.id}
          render={({ field: input }) => (
            <FormItem data-modl="form-field">
              <FieldLabel field={field} />
              <FormControl>
                <div role="group" aria-label={field.label} className="space-y-2">
                  <UploadedFiles
                    fieldId={field.id}
                    value={input.value}
                    latestFiles={() => uploadedFiles(form.getValues(field.id))}
                    onChange={input.onChange}
                    onUploadingChange={(uploading) => { onUploadingChange(field.id, uploading); }}
                  />
                </div>
              </FormControl>
              <FieldDescription field={field} />
              <FormMessage />
            </FormItem>
          )}
        />
      );
  }
}
