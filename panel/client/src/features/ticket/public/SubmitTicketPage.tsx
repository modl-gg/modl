import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { HomeLink } from '@/app/HomeLink';
import { useLocation, useParams } from 'wouter';
import { Loader2, ArrowLeft } from 'lucide-react';
import { toInAppPath } from '@/lib/utils';
import { hasVisibleText } from '@/lib/visible-text';
import { StepSlide } from '@/components/ui/Slide';
import { Button } from "@/components/ui/Button";
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "@/components/ui/Card";
import { Input } from "@/components/ui/Input";
import { Label } from "@/components/ui/Label";
import { toast } from '@/components/ui/use-toast';
import { useCreatePublicTicket } from '@/features/ticket/tickets';
import { resolveTicketEmailPolicy } from '@/features/ticket/public/ticket-email-policy';
import { useEmailDelivery, usePublicSettings } from '@/app/use-public-settings';
import { useHomePath } from '@/app/routes/use-home-path';
import { Notice } from '@/components/ui/Notice';
import { RequiredMarker } from '@/components/ui/RequiredMarker';
import { TicketFormBody, TicketSubjectInput } from '@/features/ticket/public/TicketFormBody';
import { useTicketFormUploads } from '@/features/ticket/public/use-ticket-form-uploads';
import { toastFailure } from '@/api/failure-toast';
import { refusalText } from '@/api/refusal-messages';
import {
  fieldsWithEmail,
  prepareTicketSubmission,
  ticketEmailField,
  offeredTicketForm,
  validateTicketForm,
} from '@/features/ticket/public/ticket-form';
import { useTicketFormDraft, useTicketFormNotices } from '@/features/ticket/public/use-ticket-form-draft';
import type { TicketFormSettings } from '@/features/form/forms';
import { CREATOR_NAME_MAX_LENGTH, isValidCreatorName } from '@/features/ticket/ticket-limits';
import { ticketCategoryOfName, type TicketCategory } from '@/features/ticket/ticket-categories';

const SELECTABLE_TYPES = ['support', 'bug', 'application'] as const satisfies readonly TicketCategory[];
type SelectableTicketType = typeof SELECTABLE_TYPES[number];

function selectableType(value: TicketCategory | undefined): SelectableTicketType | undefined {
  return SELECTABLE_TYPES.find((type) => type === value);
}

function submittedTicketPath(publicUrl: string | undefined, ticketId: string | undefined): string | null {
  if (publicUrl) return toInAppPath(publicUrl);
  if (ticketId) return `/ticket/${encodeURIComponent(ticketId)}`;
  return null;
}

const SubmitTicketPage = () => {
  const [, setLocation] = useLocation();
  const { type: urlType } = useParams<{ type?: string }>();
  const { t } = useTranslation();

  const ticketTypes = [
    { id: 'support', label: t('submitTicket.supportRequest') },
    { id: 'bug', label: t('submitTicket.bugReport') },
    { id: 'application', label: t('submitTicket.staffApplication') },
  ] as const;

  const [selectedType, setSelectedType] = useState<SelectableTicketType | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [formSubject, setFormSubject] = useState('');
  const { formData, currentFormData, pendingFiles, setField, selectFile, removeFile } = useTicketFormDraft();
  const { reportValidationProblem, reportRefusedAnswers, reportHiddenFiles } = useTicketFormNotices();
  const [displayName, setDisplayName] = useState('');
  const nameRefused = displayName.trim() !== '' && !isValidCreatorName(displayName.trim());
  const formUploads = useTicketFormUploads();
  const emailDelivery = useEmailDelivery();
  const createTicketMutation = useCreatePublicTicket();
  const homePath = useHomePath();

  const { data: publicSettings, isLoading: isLoadingSettings } = usePublicSettings();

  const effectiveType = selectedType ?? selectableType(urlType === undefined ? undefined : ticketCategoryOfName(urlType));
  const isApplication = effectiveType === 'application';
  const ticketForms = publicSettings?.ticketForms;
  const visitorStorageFull = publicSettings?.visitorStorageFull === true;
  const formConfig = useMemo(
    () => (effectiveType === undefined ? null : offeredTicketForm(ticketForms, effectiveType, visitorStorageFull)),
    [ticketForms, effectiveType, visitorStorageFull],
  );

  const createTicket = async (
    form: TicketFormSettings,
    ticketType: string,
    subject: string,
    creatorName: string,
    visibleSections: ReadonlySet<string>,
    email: string | null,
    emailAuthSelected: boolean,
  ) => {
    const upload = formUploads.uploaderFor({ ticketId: 'new', ticketType });
    const prepared = await prepareTicketSubmission(form, formData, visibleSections, pendingFiles, upload);
    reportHiddenFiles(prepared.hiddenExcludedFiles);

    const created = await createTicketMutation.mutateAsync({
      type: ticketType,
      subject,
      creatorName,
      creatorEmail: email,
      formData: prepared.formData,
      attachments: prepared.attachments,
      emailAuthEnabled: emailAuthSelected,
    });
    formUploads.forget(pendingFiles);

    toast({
      title: t('submitTicket.ticketSubmitted'),
      description: t('submitTicket.ticketSubmittedDesc'),
      variant: "default"
    });

    setLocation(submittedTicketPath(created.publicUrl, created.ticketId) ?? homePath);
  };

  const submitForm = async () => {
    if (effectiveType === undefined) return;

    const creatorName = displayName.trim();
    const finalSubject = isApplication
      ? t('submitTicket.staffApplicationSubject', { name: creatorName })
      : formSubject.trim();

    if (!isApplication && !hasVisibleText(finalSubject)) {
      toast({
        title: t('submitTicket.subjectRequired'),
        description: t('submitTicket.subjectRequiredDesc'),
        variant: "destructive"
      });
      return;
    }

    if (formConfig === null) {
      toast({
        title: t('submitTicket.formConfigMissing'),
        description: t('submitTicket.formConfigMissingDesc', { type: effectiveType }),
        variant: "destructive"
      });
      return;
    }

    if (!isValidCreatorName(creatorName)) {
      toast({
        title: t('submitTicket.nameRequired'),
        description: creatorName === '' ? t('submitTicket.nameRequiredDesc') : t('submitTicket.nameInvalid'),
        variant: "destructive"
      });
      return;
    }

    const emailPolicy = resolveTicketEmailPolicy(formConfig, emailDelivery);
    const emailField = ticketEmailField(t('submitTicket.emailAddress'), t('submitTicket.emailAddressDesc'), emailPolicy.emailRequired);
    const validation = validateTicketForm(formConfig, formData, emailPolicy, emailField);

    if (validation.kind !== 'valid') {
      reportValidationProblem(validation);
      return;
    }

    setIsSubmitting(true);
    try {
      await createTicket(formConfig, effectiveType, finalSubject, creatorName, validation.visibleSections, validation.email, validation.emailAuthSelected);
    } catch (error) {
      if (await reportRefusedAnswers(error, effectiveType, currentFormData)) return;
      toastFailure(error, {
        title: t('toast.error'),
        description: refusalText(error, t, t('submitTicket.createFailed')),
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const renderTicketForm = () => {
    if (isLoadingSettings) {
      return (
        <div className="flex justify-center py-8">
          <Loader2 className="h-6 w-6 animate-spin text-primary" aria-label={t('submitTicket.loadingForm')} />
        </div>
      );
    }

    if (effectiveType === undefined) return null;

    if (formConfig === null) {
      return (
        <Notice variant="error">
          {t('submitTicket.noFormConfig', { type: effectiveType })}
        </Notice>
      );
    }

    const renderEmailPolicy = resolveTicketEmailPolicy(formConfig, emailDelivery);
    const emailDescription = !emailDelivery
      ? t('submitTicket.contactEmailDesc')
      : renderEmailPolicy.emailRequired ? t('submitTicket.emailAddressDesc') : t('submitTicket.emailOptionalDesc');
    const fields = fieldsWithEmail(
      formConfig,
      renderEmailPolicy,
      ticketEmailField(t('submitTicket.emailAddress'), emailDescription, renderEmailPolicy.emailRequired),
    );

    if (fields.length === 0) {
      return (
        <Notice variant="warning">
          {t('submitTicket.emptyFormConfigDesc', { type: effectiveType })}
        </Notice>
      );
    }

    return (
      <TicketFormBody
        form={{ ...formConfig, fields }}
        formData={formData}
        onFieldChange={setField}
        pendingFiles={pendingFiles}
        onFileSelected={selectFile}
        onFileRemoved={removeFile}
        uploadMetadata={{ ticketId: 'new', ticketType: effectiveType }}
        isApplication={isApplication}
        emailAuthOptional={renderEmailPolicy.emailAuthOptional}
        isSubmitting={isSubmitting}
        onSubmit={() => { void submitForm(); }}
        leadingFields={
          <>
            <div data-modl="form-field">
              <Label htmlFor="displayName" className="mb-2 block font-medium">
                {t('submitTicket.yourName')}
                <RequiredMarker required />
              </Label>
              <Input
                id="displayName"
                type="text"
                autoComplete="username"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                maxLength={CREATOR_NAME_MAX_LENGTH}
                required
                aria-invalid={nameRefused}
                aria-describedby={nameRefused ? 'displayName-problem' : undefined}
              />
              {nameRefused && (
                <p id="displayName-problem" role="alert" className="mt-1 text-xs text-destructive-text">{t('submitTicket.nameInvalid')}</p>
              )}
            </div>

            {!isApplication && <TicketSubjectInput value={formSubject} onChange={setFormSubject} />}
          </>
        }
      />
    );
  };

  const formTitle = (type: SelectableTicketType) => {
    switch (type) {
      case 'application':
        return t('submitTicket.staffApplication');
      case 'bug':
        return t('submitTicket.bugReport');
      case 'support':
        return t('submitTicket.supportRequest');
    }
  };

  if (effectiveType !== undefined) {

    return (
      <StepSlide step={1} className="min-h-screen p-6">
        <div className="max-w-5xl mx-auto">
          <HomeLink />
          <Card data-modl="form-card" className="mb-6 shadow-card">
            <CardHeader>
              {selectedType !== null && (
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => setSelectedType(null)}
                  className="w-fit mb-2 -ml-2"
                >
                  <ArrowLeft className="h-4 w-4 mr-2" />
                  {t('common.back')}
                </Button>
              )}
              <CardTitle data-modl="form-title">{formTitle(effectiveType)}</CardTitle>
            </CardHeader>
            <CardContent>
              {renderTicketForm()}
            </CardContent>
          </Card>
        </div>
      </StepSlide>
    );
  }

  return (
    <StepSlide step={0} className="min-h-screen flex items-center justify-center p-4">
      <div className="w-full max-w-lg">
        <HomeLink />
        <Card data-modl="ticket-types" className="shadow-card">
          <CardHeader>
            <CardTitle>{t('submitTicket.submitATicket')}</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2">
            {ticketTypes.map((type) => (
              <Button
                data-modl="ticket-type"
                key={type.id}
                variant="secondary"
                onClick={() => setSelectedType(type.id)}
                className="w-full justify-start"
              >
                {type.label}
              </Button>
            ))}
          </CardContent>
        </Card>
      </div>
    </StepSlide>
  );
};

export default SubmitTicketPage;
