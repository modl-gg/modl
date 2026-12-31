import { useState } from 'react';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import { useForm, useWatch, type Resolver } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { RequiredMarker } from '@/components/ui/RequiredMarker';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardFooter, CardHeader, CardTitle } from '@/components/ui/Card';
import { Form, FormControl, FormDescription, FormField, FormItem, FormLabel, FormMessage } from '@/components/ui/Form';
import { Input } from '@/components/ui/Input';
import { Textarea } from '@/components/ui/Textarea';
import { fetchPunishmentAppealInfo, type CreateAppealInput, type PublicPunishmentAppealInfo } from '@/features/appeal/appeals';
import { toast } from '@/components/ui/use-toast';
import { toastFailure } from '@/api/failure-toast';
import { apiFieldViolations } from '@/api/http-error';
import { refusalText } from '@/api/refusal-messages';
import { useEmailDelivery, usePublicSettings, useVisitorStorageFull } from '@/app/use-public-settings';
import { useUploadingFields } from '@/features/media/use-uploading-fields';
import {
  FALLBACK_REASON_FIELD_ID,
  appealFieldDefaults,
  appealFieldSchemas,
  appealSubmission,
  carriedAppealAnswers,
  fileSlotsOfField,
  textValue,
  visibleAppealSections,
  type AppealFormValues,
  type AppealValidationMessages,
} from '@/features/appeal/appeal-form';
import { byOrder, requestedFields } from '@/features/form/form-definition';
import { violationText } from '@/features/form/violation-text';
import { trimmedEmail } from '@/features/auth/form-schemas';
import { cn } from '@/lib/utils';
import { z } from '@/lib/zod';
import type { AppealFormSettings } from '@/features/form/forms';
import { resolveAppealEmailPolicy } from '@/features/ticket/public/ticket-email-policy';
import { AppealFormField } from './AppealFormField';

const DEFAULT_SECTION_ID = 'default_section';

function defaultAppealForm(t: TFunction): AppealFormSettings {
  return {
    fields: [
      {
        id: FALLBACK_REASON_FIELD_ID,
        type: 'textarea',
        label: t('appeals.appealReason'),
        description: t('appeals.defaultReasonDesc'),
        required: true,
        order: 1,
        sectionId: DEFAULT_SECTION_ID,
      },
    ],
    sections: [{ id: DEFAULT_SECTION_ID, title: t('appeals.defaultSectionTitle'), order: 0 }],
  };
}

function validationMessages(t: TFunction): AppealValidationMessages {
  return {
    required: (label) => t('appeals.validation.required', { label }),
    tooShort: (label, count) => t('appeals.validation.tooShort', { label, count }),
    mustBeChecked: (label) => t('appeals.validation.mustBeChecked', { label }),
    selectAtLeastOne: (label) => t('appeals.validation.selectAtLeastOne', { label }),
    explanationTooShort: (count) => t('appeals.validation.explanationTooShort', { count }),
  };
}

interface AppealFormProps {
  readonly info: PublicPunishmentAppealInfo;
  readonly initialEmail: string;
  readonly onEmailChange: (email: string) => void;
  readonly hidden: boolean;
  readonly isSending: boolean;
  readonly onSubmit: (appeal: CreateAppealInput, onRefusedAnswers: (error: unknown) => void) => void;
}

export function AppealForm({ info, initialEmail, onEmailChange, hidden, isSending, onSubmit }: AppealFormProps) {
  const { t } = useTranslation();
  const { isUploading, uploadingFields, markUploading } = useUploadingFields();
  const canSubmit = !isUploading && !isSending;
  const { emailRequired, showEmailField } = resolveAppealEmailPolicy(useEmailDelivery());
  const { refetch: refetchSettings } = usePublicSettings();
  const [offeredForm, setOfferedForm] = useState(info.appealForm);
  const visitorStorageFull = useVisitorStorageFull();
  const settingsOf = (offered: AppealFormSettings | null, storageFull: boolean): AppealFormSettings => {
    const current = offered ?? defaultAppealForm(t);
    return { ...current, fields: requestedFields(current.fields, storageFull) };
  };
  const settings = settingsOf(offeredForm, visitorStorageFull);

  const validEmail = trimmedEmail(t('submitTicket.invalidEmailDesc'));
  const emailSchema = emailRequired ? validEmail : z.union([z.literal(''), validEmail]).optional();
  const schemaFor = (offered: AppealFormSettings, values: AppealFormValues): z.ZodType<AppealFormValues, AppealFormValues> => z.object({
    ...appealFieldSchemas(offered, values, validationMessages(t)),
    banId: z.string(),
    email: emailSchema,
  });
  const resolver: Resolver<AppealFormValues, unknown> = async (values, context, options) =>
    zodResolver(schemaFor(settings, values))(values, context, options);

  const form = useForm<AppealFormValues>({
    resolver,
    defaultValues: { banId: info.id, email: initialEmail, ...appealFieldDefaults(settings.fields) },
  });
  const answers = useWatch({ control: form.control });
  const visibleSections = visibleAppealSections(settings, answers);

  const reportRefusal = (error: unknown) => {
    toastFailure(error, { title: t('appeals.error'), description: refusalText(error, t, t('appeals.submitFailed')) });
  };

  const showRefusedAnswers = async (error: unknown) => {
    const [lookup, refreshed] = await Promise.all([fetchPunishmentAppealInfo(info.id).catch(() => null), refetchSettings()]);
    const current = lookup?.kind === 'found' ? lookup.info.appealForm : offeredForm;
    const currentSettings = settingsOf(current, refreshed.data?.visitorStorageFull ?? visitorStorageFull);
    const carried = carriedAppealAnswers(currentSettings.fields, form.getValues());
    setOfferedForm(current);
    form.reset(carried);

    const issues = schemaFor(currentSettings, carried).safeParse(carried).error?.issues ?? [];
    const labels = new Map([['email', t('submitTicket.emailAddress')], ...currentSettings.fields.map((field) => [field.id, field.label] as const)]);
    const problems = new Map(apiFieldViolations(error).flatMap((violation) => {
      const label = labels.get(violation.field);
      return label === undefined ? [] : [[violation.field, violationText(violation, label, t)] as const];
    }));
    for (const issue of issues) problems.set(String(issue.path[0]), issue.message);
    problems.forEach((message, id) => { form.setError(id, { message }); });
    const [firstProblem] = problems.values();
    if (firstProblem === undefined) {
      reportRefusal(error);
      return;
    }
    toast({ title: t('appeals.error'), description: firstProblem, variant: 'destructive' });
  };

  const createFrom = form.handleSubmit((values) => {
    const { additionalData, attachments } = appealSubmission(settings, values);
    onSubmit({
      punishmentId: info.id,
      playerUuid: info.playerUuid,
      email: values.email?.trim() ?? '',
      additionalData,
      attachments,
    }, (error) => { void showRefusedAnswers(error); });
  });

  const submit = () => {
    if (canSubmit) void createFrom();
  };

  return (
    <Card data-modl="form-card" className={cn('shadow-card', hidden && 'hidden')}>
      <CardHeader>
        <CardTitle data-modl="form-title">{t('appeals.submitAppeal')}</CardTitle>
      </CardHeader>
      <CardContent>
        <Form {...form}>
          <form data-modl="form" onSubmit={(event) => {
            event.preventDefault();
            submit();
          }} className="space-y-4">
            {showEmailField && (
              <FormField
                control={form.control}
                name="email"
                render={({ field }) => (
                  <FormItem data-modl="form-field">
                    <FormLabel>
                      {t('submitTicket.emailAddress')}
                      <RequiredMarker required={emailRequired} />
                    </FormLabel>
                    <FormControl>
                      <Input
                        {...field}
                        type="email"
                        placeholder={t('appeals.emailPlaceholder')}
                        aria-required={emailRequired}
                        onChange={(event) => {
                          field.onChange(event);
                          onEmailChange(event.target.value);
                        }}
                      />
                    </FormControl>
                    <FormDescription>{t('appeals.emailDesc')}</FormDescription>
                    <FormMessage />
                  </FormItem>
                )}
              />
            )}

            {byOrder(settings.sections)
              .filter((section) => visibleSections.has(section.id))
              .map((section) => (
                <section data-modl="form-section" key={section.id} className="space-y-4 border-t pt-4">
                  <div>
                    <h3 className="text-base font-semibold">{section.title}</h3>
                    {section.description && <p className="text-sm text-muted-foreground mt-1">{section.description}</p>}
                  </div>
                  {byOrder(settings.fields.filter((field) => field.sectionId === section.id)).map((field) => (
                    <AppealFormField key={field.id} form={form} field={field} fileSlots={fileSlotsOfField(settings, answers, uploadingFields, field.id)} onUploadingChange={markUploading} />
                  ))}
                </section>
              ))}

            {byOrder(settings.fields.filter((field) => !field.sectionId)).map((field) => (
              <AppealFormField key={field.id} form={form} field={field} fileSlots={fileSlotsOfField(settings, answers, uploadingFields, field.id)} onUploadingChange={markUploading} />
            ))}

            {settings.fields.length === 0 && (
              <FormField
                control={form.control}
                name={FALLBACK_REASON_FIELD_ID}
                render={({ field }) => (
                  <FormItem data-modl="form-field">
                    <FormLabel>
                      {t('appeals.appealReason')}
                      <RequiredMarker required />
                    </FormLabel>
                    <FormControl>
                      <Textarea
                        {...field}
                        maxLength={MESSAGE_MAX_LENGTH}
                        value={textValue(field.value)}
                        placeholder={t('appeals.appealReasonPlaceholder')}
                        aria-required
                        className="min-h-[120px]"
                      />
                    </FormControl>
                    <FormDescription>{t('appeals.appealReasonDesc')}</FormDescription>
                    <FormMessage />
                  </FormItem>
                )}
              />
            )}
          </form>
        </Form>
      </CardContent>
      <CardFooter>
        <Button
          data-modl="submit-button"
          type="submit"
          className="w-full"
          disabled={!canSubmit}
          onClick={submit}
        >
          {isSending ? t('playerTicket.submitting') : t('appeals.submitAppeal')}
        </Button>
      </CardFooter>
    </Card>
  );
}
