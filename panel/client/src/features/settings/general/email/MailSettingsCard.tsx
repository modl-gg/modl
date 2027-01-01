import { useId, useMemo, useState, type ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Controller, useForm, useWatch, type Control } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from '@/lib/zod';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field, type FieldLayout } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { TrashSolid } from '@/components/ui/solid-icons';
import { checkPassed, useCheckOutcome, type CheckOutcome } from '@/features/settings/save/use-check-outcome';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { usePermissions } from '@/app/session/use-permissions';
import {
  classifyMailSaveFailure,
  useMailSettings,
  useRemoveMailSettings,
  useSaveMailSettings,
  useSendTestMail,
  type MailCredentials,
  type MailFailureReason,
  type MailSettingsState,
  type MailTestResult,
} from '@/features/settings/general/email/mail-settings';
import { trimmedEmail } from '@/features/auth/form-schemas';
import { optionalField } from '@/lib/defined-fields';
import { needsPasswordEntry } from '@/features/settings/general/email/mail-password-reuse';
import { useBeforeContinue, useContinueReady } from '@/features/setup/use-before-continue';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsPageAction } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { PORT_RANGE, portOf } from '@/lib/network-port';
import { useSettingsSaveSource } from '../../save/SettingsSaveScope';

const DEFAULT_SMTP_PORT = '587';
const HOST_MAX_LENGTH = 253;
const USERNAME_MAX_LENGTH = 254;
const PASSWORD_MAX_LENGTH = 1024;

const FAILURE_MESSAGES: Record<MailFailureReason, string> = {
  'connect-failed': 'settings.mail.failureConnect',
  'tls-failed': 'settings.mail.failureTls',
  'auth-failed': 'settings.mail.failureAuth',
  rejected: 'settings.mail.failureRejected',
  'timed-out': 'settings.mail.failureTimeout',
};

type MailFeedback =
  | { kind: 'failure'; titleKey: string; reason: MailFailureReason; detail: string }
  | { kind: 'error'; messageKey: string };

function testFeedback(outcome: CheckOutcome<MailTestResult> | null): MailFeedback | null {
  if (outcome === null) return null;
  if (outcome.kind === 'error') return { kind: 'error', messageKey: 'settings.mail.testError' };
  const { result } = outcome;
  if (result.outcome === 'delivered') return null;
  return { kind: 'failure', titleKey: 'settings.mail.testFailed', reason: result.outcome, detail: result.detail };
}

function useMailSchema(stored: MailSettingsState) {
  const { t } = useTranslation();
  return useMemo(() => z.object({
    host: z.string().trim().min(1, { error: t('settings.mail.hostRequired') }).max(HOST_MAX_LENGTH, { error: t('settings.mail.hostTooLong') }),
    port: z.string().trim().refine((port) => portOf(port) !== null, { error: t('settings.mail.portInvalid', { min: PORT_RANGE.min, max: PORT_RANGE.max }) }),
    username: z.string().trim().max(USERNAME_MAX_LENGTH, { error: t('settings.mail.usernameTooLong') }),
    password: z.string().max(PASSWORD_MAX_LENGTH, { error: t('settings.mail.passwordTooLong') }),
    from: trimmedEmail(t('settings.mail.fromInvalid')),
    starttls: z.boolean(),
  }).superRefine((values, context) => {
    if (values.password.length === 0 && needsPasswordEntry({ ...values, port: Number(values.port) }, stored)) {
      context.addIssue({ code: 'custom', path: ['password'], message: t('settings.mail.passwordRequired') });
    }
  }), [t, stored]);
}

type MailFormValues = z.infer<ReturnType<typeof useMailSchema>>;

function formValuesOf(state: MailSettingsState): MailFormValues {
  const settings = state.settings;
  return {
    host: settings?.host ?? '',
    port: settings && settings.port > 0 ? String(settings.port) : DEFAULT_SMTP_PORT,
    username: settings?.username ?? '',
    password: '',
    from: settings?.from ?? '',
    starttls: settings?.starttls ?? true,
  };
}

const MAIL_FIELDS = ['host', 'port', 'username', 'password', 'from', 'starttls'] as const satisfies readonly (keyof MailFormValues)[];

function credentialsOf(values: MailFormValues): MailCredentials {
  return {
    settings: {
      host: values.host,
      port: Number(values.port),
      username: values.username,
      from: values.from,
      starttls: values.starttls,
    },
    ...optionalField('password', values.password.length > 0 ? values.password : undefined),
  };
}

function MailFeedbackNotice({ feedback }: { feedback: MailFeedback }) {
  const { t } = useTranslation();

  switch (feedback.kind) {
    case 'failure':
      return (
        <Notice variant="error" title={t(feedback.titleKey)} announce>
          <p>{t(FAILURE_MESSAGES[feedback.reason])}</p>
          {feedback.detail && <p className="mt-1 font-mono text-xs break-all">{feedback.detail}</p>}
        </Notice>
      );
    case 'error':
      return <Notice variant="error" announce>{t(feedback.messageKey)}</Notice>;
  }
}

interface MailTextFieldProps extends Omit<ComponentProps<typeof Input>, 'name' | 'value' | 'onChange' | 'onBlur' | 'ref'> {
  control: Control<MailFormValues>;
  name: Exclude<keyof MailFormValues, 'starttls'>;
  label: string;
  error?: string | undefined;
  layout?: FieldLayout;
}

function MailTextField({ control, name, label, error, layout = 'wide', ...inputProps }: MailTextFieldProps) {
  return (
    <Controller
      control={control}
      name={name}
      render={({ field: { value, onChange, onBlur, ref }, fieldState }) => (
        <Field layout={layout} label={label} error={fieldState.error?.message ?? error}>
          {(described) => (
            <Input autoComplete="off" {...inputProps} {...described} ref={ref} name={name} value={value} onChange={onChange} onBlur={onBlur} />
          )}
        </Field>
      )}
    />
  );
}

interface MailSettingsFormProps {
  state: MailSettingsState;
  inPageHeader: boolean;
}

function MailSettingsForm({ state, inPageHeader }: MailSettingsFormProps) {
  const { t } = useTranslation();
  const starttlsId = useId();
  const schema = useMailSchema(state);
  const saveMail = useSaveMailSettings();
  const removeMail = useRemoveMailSettings();
  const sendTest = useSendTestMail();
  const confirmation = useConfirmation();
  const [feedback, setFeedback] = useState<MailFeedback | null>(null);
  const managed = state.source === 'config';
  const busy = saveMail.isPending || removeMail.isPending || sendTest.isPending;

  const savedValues = useMemo(() => formValuesOf(state), [state]);
  const form = useForm<MailFormValues>({
    resolver: zodResolver(schema),
    mode: 'onChange',
    values: savedValues,
    resetOptions: { keepDirtyValues: true },
  });
  const { isValid } = form.formState;
  const watched = useWatch({ control: form.control });
  const isDirty = MAIL_FIELDS.some((field) => watched[field] !== savedValues[field]);
  const current = { ...savedValues, ...watched };
  const passwordMissing = isDirty && current.password === '' && needsPasswordEntry({ ...current, port: Number(current.port) }, state);
  const check = useCheckOutcome<MailTestResult>(JSON.stringify(watched));
  const testFailure = testFeedback(check.outcome);

  const recordSaveFailure = (error: unknown) => {
    const failure = classifyMailSaveFailure(error);
    if (failure.kind === 'refused') {
      setFeedback({ kind: 'failure', titleKey: 'settings.mail.saveRefused', reason: failure.reason, detail: failure.detail });
      return;
    }
    if (failure.kind === 'password-required') {
      form.setError('password', { type: 'server', message: t('settings.mail.passwordRequired') }, { shouldFocus: true });
      return;
    }
    setFeedback({ kind: 'error', messageKey: failure.kind === 'managed-by-config' ? 'settings.mail.managedNow' : 'settings.mail.saveFailed' });
  };

  const save = async (submitted: MailFormValues): Promise<boolean> => {
    setFeedback(null);
    try {
      const tested = JSON.stringify(form.getValues());
      const saved = await saveMail.mutateAsync(credentialsOf(submitted));
      form.reset(formValuesOf(saved), { keepDirtyValues: false });
      check.carry(tested, JSON.stringify(form.getValues()));
      return true;
    } catch (error) {
      recordSaveFailure(error);
      return false;
    }
  };

  useContinueReady(isDirty ? isValid : state.source !== 'none');

  const submit = async () => new Promise<boolean>((resolve) => {
    void form.handleSubmit(async (submitted) => { resolve(await save(submitted)); }, () => { resolve(false); })();
  });

  useBeforeContinue(async () => {
    if (managed || !isDirty) return Promise.resolve(true);
    return submit();
  });

  useSettingsSaveSource({
    isDirty: !managed && isDirty,
    isValid,
    save: submit,
    reset: () => {
      setFeedback(null);
      form.reset(savedValues, { keepDirtyValues: false });
    },
  });

  const runTest = async (credentials: MailCredentials | null) => {
    setFeedback(null);
    await check.run(async () => sendTest.mutateAsync(credentials));
  };

  const testMail = () => {
    if (managed) {
      void runTest(null);
      return;
    }
    void form.handleSubmit(async (submitted) => runTest(credentialsOf(submitted)))();
  };

  const remove = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.mail.removeTitle'),
      description: t('settings.mail.removeDesc'),
      action: t('settings.mail.remove'),
      destructive: true,
    });
    if (!confirmed) return;
    setFeedback(null);
    try {
      await removeMail.mutateAsync();
    } catch (error) {
      recordSaveFailure(error);
    }
  };

  const testButton = (
    <CheckButton
      label={t('settings.mail.sendTest')}
      pending={sendTest.isPending}
      disabled={busy}
      lockedReason={managed || isValid ? undefined : t('settings.needs.fields')}
      passed={checkPassed(check.outcome, (result) => result.outcome === 'delivered')}
      inPageHeader={inPageHeader}
      onClick={testMail}
    />
  );
  const removeButton = state.source === 'panel' && (
    <IconAction variant="secondary" icon={TrashSolid} label={t('settings.mail.remove')} destructive disabled={busy} onClick={() => { void remove(); }} />
  );
  const field = { control: form.control, disabled: managed || busy };

  return (
    <PageForm className="space-y-5">
      {inPageHeader && <SettingsPageAction>{testButton}{removeButton}</SettingsPageAction>}
      {managed && <Notice variant="info">{t('settings.mail.statusConfig')}</Notice>}
      {feedback && <MailFeedbackNotice feedback={feedback} />}
      {testFailure && <MailFeedbackNotice feedback={testFailure} />}
      <MailTextField {...field} name="host" label={t('settings.mail.host')} spellCheck={false} placeholder={t('settings.mail.hostPlaceholder')} />
      <MailTextField {...field} name="username" label={t('settings.mail.username')} spellCheck={false} />
      <MailTextField
        {...field}
        name="password"
        label={t('settings.mail.password')}
        type="password"
        error={passwordMissing ? t('settings.mail.passwordRequired') : undefined}
        autoComplete="new-password"
        placeholder={state.passwordSet ? t('settings.mail.passwordKeepPlaceholder') : undefined}
      />
      <MailTextField {...field} name="from" label={t('settings.mail.from')} type="email" placeholder={t('settings.mail.fromPlaceholder')} />
      <AdvancedSettings>
        <MailTextField {...field} name="port" label={t('settings.mail.port')} layout="row" className="w-40" inputMode="numeric" maxLength={5} />
        <Controller
          control={form.control}
          name="starttls"
          render={({ field: { value, onChange } }) => (
            <SwitchRow id={starttlsId} label={t('settings.mail.starttls')} checked={value} disabled={field.disabled} onChange={onChange} />
          )}
        />
      </AdvancedSettings>
      {!inPageHeader && <div className="flex flex-wrap items-center gap-2">{testButton}{removeButton}</div>}
      {confirmation.dialog}
    </PageForm>
  );
}

const MailSettingsCard = ({ inPageHeader = false }: { inPageHeader?: boolean }) => {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const settings = useMailSettings({ enabled: isSuperAdmin });

  if (!isSuperAdmin) return null;
  if (settings.data === undefined) return <SettingsLoadPlaceholder loads={[settings]} failureMessage={t('settings.mail.loadFailed')} />;
  return <MailSettingsForm state={settings.data} inPageHeader={inPageHeader} />;
};

export default MailSettingsCard;
