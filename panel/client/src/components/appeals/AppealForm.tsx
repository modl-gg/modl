import { useForm, useWatch, type Resolver } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { RequiredMarker } from '@/components/public/RequiredMarker';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardFooter, CardHeader, CardTitle } from '@/components/ui/card';
import { Form, FormControl, FormDescription, FormField, FormItem, FormLabel, FormMessage } from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import { Textarea } from '@/components/ui/textarea';
import { isPunishmentNotActiveError, useCreateAppeal, type PublicPunishmentAppealInfo } from '@/hooks/data/appeals';
import { useEmailDelivery } from '@/hooks/use-public-settings';
import { toast } from '@/hooks/use-toast';
import { useUploadingFields } from '@/hooks/use-uploading-fields';
import {
  FALLBACK_REASON_FIELD_ID,
  appealFieldDefaults,
  appealFieldSchemas,
  appealSubmission,
  textValue,
  visibleAppealSections,
  type AppealFormValues,
  type AppealValidationMessages,
} from '@/lib/appeal-form';
import { toastFailure } from '@/lib/failure-toast';
import { byOrder } from '@/lib/form-definition';
import { trimmedEmail } from '@/lib/form-schemas';
import { refusalText } from '@/lib/refusal-messages';
import { z } from '@/lib/zod';
import type { AppealFormSettings } from '@/types/forms';
import { resolveAppealEmailPolicy } from '@/utils/ticket-email-policy';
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
  readonly onCreated: (publicUrl: string) => void;
  readonly onPunishmentEnded: () => void;
}

export function AppealForm({ info, initialEmail, onEmailChange, onCreated, onPunishmentEnded }: AppealFormProps) {
  const { t } = useTranslation();
  const createAppeal = useCreateAppeal();
  const { isUploading, markUploading } = useUploadingFields();
  const canSubmit = !isUploading && !createAppeal.isPending;
  const { emailRequired, showEmailField } = resolveAppealEmailPolicy(useEmailDelivery());
  const settings = info.appealForm ?? defaultAppealForm(t);

  const validEmail = trimmedEmail(t('submitTicket.invalidEmailDesc'));
  const emailSchema = emailRequired ? validEmail : z.union([z.literal(''), validEmail]).optional();
  const schemaFor = (values: AppealFormValues): z.ZodType<AppealFormValues, AppealFormValues> => z.object({
    ...appealFieldSchemas(settings, values, validationMessages(t)),
    banId: z.string(),
    email: emailSchema,
  });
  const resolver: Resolver<AppealFormValues, unknown> = async (values, context, options) =>
    zodResolver(schemaFor(values))(values, context, options);

  const form = useForm<AppealFormValues>({
    resolver,
    defaultValues: { banId: info.id, email: initialEmail, ...appealFieldDefaults(settings.fields) },
  });
  const visibleSections = visibleAppealSections(settings, useWatch({ control: form.control }));

  const createFrom = form.handleSubmit((values) => {
    const { additionalData, attachments, fieldLabels } = appealSubmission(settings, values, t('appeals.appealReason'));
    createAppeal.mutate({
      punishmentId: info.id,
      playerUuid: info.playerUuid,
      email: values.email?.trim() ?? '',
      additionalData,
      attachments,
      fieldLabels,
    }, {
      onSuccess: (created) => {
        toast({ title: t('appeals.appealSubmitted'), description: t('appeals.appealSubmittedDesc', { id: info.id }) });
        onCreated(created.publicUrl);
      },
      onError: (error) => {
        if (isPunishmentNotActiveError(error)) {
          onPunishmentEnded();
          return;
        }
        toastFailure(error, { title: t('appeals.error'), description: refusalText(error, t, t('appeals.submitFailed')) });
      },
    });
  });

  const submit = () => {
    if (canSubmit) void createFrom();
  };

  return (
    <Card data-modl="form-card" className="shadow-card">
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
                    <AppealFormField key={field.id} form={form} field={field} onUploadingChange={markUploading} />
                  ))}
                </section>
              ))}

            {byOrder(settings.fields.filter((field) => !field.sectionId)).map((field) => (
              <AppealFormField key={field.id} form={form} field={field} onUploadingChange={markUploading} />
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
          {createAppeal.isPending ? t('playerTicket.submitting') : t('appeals.submitAppeal')}
        </Button>
      </CardFooter>
    </Card>
  );
}
