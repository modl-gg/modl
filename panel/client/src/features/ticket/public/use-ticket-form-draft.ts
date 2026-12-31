import { useCallback, useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { apiFieldViolations } from '@/api/http-error';
import { usePublicSettings } from '@/app/use-public-settings';
import { toast } from '@/components/ui/use-toast';
import { violationText } from '@/features/form/violation-text';
import { resolveTicketEmailPolicy } from '@/features/ticket/public/ticket-email-policy';
import {
  fieldsWithEmail,
  offeredTicketForm,
  ticketEmailField,
  ticketValidationProblem,
  validateTicketForm,
  type TicketFormData,
  type TicketFormValidation,
  type TicketPendingFiles,
} from '@/features/ticket/public/ticket-form';

export function useTicketFormDraft() {
  const [formData, setFormData] = useState<TicketFormData>({});
  const [pendingFiles, setPendingFiles] = useState<TicketPendingFiles>({});
  const formDataRef = useRef(formData);

  useEffect(() => {
    formDataRef.current = formData;
  }, [formData]);

  const currentFormData = useCallback(() => formDataRef.current, []);

  const setField = useCallback((fieldId: string, value: string) => {
    setFormData((prev) => ({ ...prev, [fieldId]: value }));
  }, []);

  const selectFile = useCallback((fieldId: string, file: File) => {
    setFormData((prev) => ({ ...prev, [fieldId]: file.name }));
    setPendingFiles((prev) => ({ ...prev, [fieldId]: [file] }));
  }, []);

  const removeFile = useCallback((fieldId: string) => {
    setFormData((prev) => ({ ...prev, [fieldId]: '' }));
    setPendingFiles((prev) => ({ ...prev, [fieldId]: [] }));
  }, []);

  return { formData, currentFormData, pendingFiles, setField, selectFile, removeFile };
}

export function useTicketFormNotices() {
  const { t } = useTranslation();
  const { refetch: refetchSettings } = usePublicSettings();

  const reportValidationProblem = (validation: TicketFormValidation): boolean => {
    const problem = ticketValidationProblem(validation);
    if (problem === null) return false;
    toast({ title: t(problem.titleKey), description: t(problem.descriptionKey, problem.values ?? {}), variant: 'destructive' });
    return true;
  };

  const reportHiddenFiles = (count: number) => {
    if (count === 0) return;
    toast({
      title: t('submitTicket.hiddenAttachmentsExcluded'),
      description: t('submitTicket.hiddenAttachmentsExcludedDesc', { count }),
    });
  };

  const reportRefusedAnswers = async (error: unknown, ticketType: string, currentFormData: () => TicketFormData): Promise<boolean> => {
    const violations = apiFieldViolations(error);
    if (violations.length === 0) return false;
    const { data: settings } = await refetchSettings();
    if (settings === undefined) return false;
    const form = offeredTicketForm(settings.ticketForms, ticketType, settings.visitorStorageFull);
    if (form === null) return false;

    const emailPolicy = resolveTicketEmailPolicy(form, settings.emailDelivery);
    const emailField = ticketEmailField(t('submitTicket.emailAddress'), t('submitTicket.emailAddressDesc'), emailPolicy.emailRequired);
    if (reportValidationProblem(validateTicketForm(form, currentFormData(), emailPolicy, emailField))) return true;

    const labels = new Map(fieldsWithEmail(form, emailPolicy, emailField).map((field) => [field.id, field.label]));
    const refused = violations.find((violation) => labels.has(violation.field));
    if (refused === undefined) return false;
    toast({
      title: t('toast.error'),
      description: violationText(refused, labels.get(refused.field) ?? refused.field, t),
      variant: 'destructive',
    });
    return true;
  };

  return { reportValidationProblem, reportRefusedAnswers, reportHiddenFiles };
}
