import type { ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { PageForm } from '@/components/ui/ActionForm';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { Notice } from '@/components/ui/Notice';
import { PencilSolid } from '@/components/ui/solid-icons';
import { Switch } from '@/components/ui/Switch';
import { useTestWebhook, type WebhookConfiguration } from '@/features/settings/general/webhooks/webhook-settings';
import { WEBHOOK_LIMITS } from '@/features/settings/limits';
import { checkPassed, useCheckOutcome } from '@/features/settings/save/use-check-outcome';
import { settingsItemPath } from '@/features/settings/settings-access';
import { formatDate } from '@/lib/time/date-utils';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsPageAction, useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { useWebhookDraft } from './use-webhook-draft';
import { DEFAULT_BOT_NAME, isValidRoleId, type EmbedTemplateType, type WebhookDraft } from './webhook-draft';
import { WEBHOOK_EVENTS, WEBHOOK_EVENT_LABEL_KEYS } from './webhook-events';
import { WebhookUrlField } from './WebhookUrlField';

const ADMIN_ROLE_ID_PLACEHOLDER = '123456789012345678';

const AVATAR_URL_PLACEHOLDER = 'https://cdn.discordapp.com/...';

interface WebhookTest {
  passed: boolean;
  failureBefore: number | null;
}

type DeliveryFailure = WebhookConfiguration['lastDeliveryFailure'];

function useWebhookTest(version: number | undefined, lastFailure: DeliveryFailure) {
  const testWebhook = useTestWebhook();
  const check = useCheckOutcome<WebhookTest>(String(version));
  const passed = checkPassed(check.outcome, (result) => result.passed);
  const failureReported = check.outcome?.kind === 'result'
    && lastFailure?.event === 'test'
    && lastFailure.failedAt !== check.outcome.result.failureBefore;

  const run = () => {
    const failureBefore = lastFailure?.event === 'test' ? lastFailure.failedAt : null;
    void check.run(async () => {
      try {
        await testWebhook.mutateAsync();
        return { passed: true, failureBefore };
      } catch {
        return { passed: false, failureBefore };
      }
    });
  };

  return { run, passed, pending: testWebhook.isPending, failedUnreported: passed === false && !failureReported };
}

function testNeeds({ unsaved, enabled, hasUrl }: { unsaved: boolean; enabled: boolean; hasUrl: boolean }): string | undefined {
  if (!hasUrl) return 'settings.needs.webhookUrl';
  if (!enabled) return 'settings.needs.webhookOn';
  return unsaved ? 'settings.needs.webhookSaved' : undefined;
}

interface TextRowProps extends Omit<ComponentProps<typeof Input>, 'onChange'> {
  label: string;
  error?: string | undefined;
  onChange: (value: string) => void;
}

function TextRow({ label, error, onChange, ...inputProps }: TextRowProps) {
  return (
    <Field layout="wide" label={label} error={error}>
      {(control) => <Input {...inputProps} {...control} onChange={(event) => { onChange(event.target.value); }} />}
    </Field>
  );
}

interface EventRowProps {
  event: EmbedTemplateType;
  settings: WebhookDraft;
  disabled: boolean;
  onEnabledChange: (enabled: boolean) => void;
}

function EventRow({ event, settings, disabled, onEnabledChange }: EventRowProps) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const label = t(WEBHOOK_EVENT_LABEL_KEYS[event]);
  const editorPath = settingsItemPath('webhooks', event);
  return (
    <ListRow
      title={label}
      href={disabled ? undefined : editorPath}
      actions={(
        <div className="flex items-center gap-4">
          {!disabled && <IconAction variant="secondary" icon={PencilSolid} label={t('settings.webhook.editMessage')} onClick={() => { navigate(editorPath); }} />}
          <Switch aria-label={label} checked={settings.notifications[event]} disabled={disabled} onCheckedChange={onEnabledChange} />
        </div>
      )}
    />
  );
}

export default function WebhookSettings() {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { load, draft } = useWebhookDraft(canModify);
  const stored = load.data?.value;
  const lastFailure = stored?.lastDeliveryFailure;
  const test = useWebhookTest(load.data?.version, lastFailure);
  const settings = draft.value;
  const savedUrl = stored?.discordWebhookConfigured === true;
  const needs = testNeeds({
    unsaved: draft.isDirty,
    enabled: settings.enabled,
    hasUrl: settings.replacementWebhookUrl === null ? savedUrl : settings.replacementWebhookUrl !== '',
  });

  const change = (updates: Partial<WebhookDraft>) => {
    draft.update((current) => ({ ...current, ...updates }));
  };

  if (!isSettingsLoadReady([load])) return <SettingsLoadPlaceholder loads={[load]} failureMessage={t('settings.webhook.loadFailed')} />;

  return (
    <SettingsSections>
      <PageForm>
        <SettingsPageAction>
          <CheckButton
            label={t('settings.webhook.test')}
            pending={test.pending}
            lockedReason={needs === undefined ? undefined : t(needs)}
            passed={test.passed}
            inPageHeader
            onClick={test.run}
          />
        </SettingsPageAction>
        <SettingsSection>
          {test.failedUnreported && <Notice variant="error" announce>{t('settings.webhook.testFailedDesc')}</Notice>}
          {lastFailure !== undefined && (
            <Notice variant="warning">
              {t('settings.webhook.lastFailure', {
                time: formatDate(new Date(lastFailure.failedAt).toISOString()),
                event: t(`settings.webhook.failureEvents.${lastFailure.event}`),
                reason: t(`settings.webhook.failureReasons.${lastFailure.reason}`, { status: lastFailure.httpStatus }),
              })}
            </Notice>
          )}
          <SwitchRow
            id="webhook-enabled"
            label={t('settings.webhook.enableWebhook')}
            checked={settings.enabled}
            disabled={!canModify}
            onChange={(enabled) => { change({ enabled }); }}
          />
          <WebhookUrlField
            replacement={settings.replacementWebhookUrl}
            savedSuffix={savedUrl ? stored.discordWebhookUrlSuffix : null}
            disabled={!canModify}
            onChange={(replacementWebhookUrl) => { change({ replacementWebhookUrl }); }}
          />
          <TextRow
            label={t('settings.webhook.adminRoleId')}
            error={isValidRoleId(settings.discordAdminRoleId) ? undefined : t('settings.webhook.adminRoleIdInvalid')}
            placeholder={ADMIN_ROLE_ID_PLACEHOLDER}
            value={settings.discordAdminRoleId}
            disabled={!canModify}
            onChange={(discordAdminRoleId) => { change({ discordAdminRoleId }); }}
          />
          <TextRow
            label={t('settings.webhook.botName')}
            placeholder={DEFAULT_BOT_NAME}
            value={settings.botName}
            maxLength={WEBHOOK_LIMITS.botNameLength}
            disabled={!canModify}
            onChange={(botName) => { change({ botName }); }}
          />
          <TextRow
            label={t('settings.webhook.avatarUrl')}
            placeholder={AVATAR_URL_PLACEHOLDER}
            value={settings.avatarUrl}
            maxLength={WEBHOOK_LIMITS.avatarUrlLength}
            disabled={!canModify}
            onChange={(avatarUrl) => { change({ avatarUrl }); }}
          />
        </SettingsSection>
      </PageForm>
      <ListGroup title={t('settings.webhook.notificationTypes')}>
        <ListRows>
          {WEBHOOK_EVENTS.map((event) => (
            <EventRow
              key={event}
              event={event}
              settings={settings}
              disabled={!canModify}
              onEnabledChange={(enabled) => {
                draft.update((current) => ({ ...current, notifications: { ...current.notifications, [event]: enabled } }));
              }}
            />
          ))}
        </ListRows>
      </ListGroup>
    </SettingsSections>
  );
}
