import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import type { TFunction } from 'i18next';
import { ChevronDown, Eye, EyeOff } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Switch } from '@/components/ui/Switch';
import { Notice } from '@/components/ui/Notice';
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@/components/ui/Collapsible';
import { checkPassed, useCheckOutcome } from '@/features/settings/save/use-check-outcome';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { usePermissions } from '@/app/session/use-permissions';
import {
  useSaveWebhookSettings,
  useTestWebhook,
  useWebhookSettings,
  type WebhookConfiguration,
} from '@/features/settings/general/webhooks/webhook-settings';
import type { VersionedSettings } from '@/features/settings/save/versioned-settings';
import { WEBHOOK_LIMITS } from '@/features/settings/limits';
import { formatDate } from '@/lib/time/date-utils';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { useSettingsDraft } from '../../save/use-settings-draft';
import EmbedTemplateEditor from './EmbedTemplateEditor';
import {
  DEFAULT_BOT_NAME,
  embedTemplateProblems,
  isValidRoleId,
  isValidWebhookDraft,
  webhookConfigurationOfDraft,
  webhookDraftOf,
  type EditableEmbedTemplate,
  type EmbedTemplateType,
  type WebhookDraft,
} from './webhook-draft';

const WEBHOOK_URL_PLACEHOLDER = 'https://discord.com/api/webhooks/...';

const ADMIN_ROLE_ID_PLACEHOLDER = '123456789012345678';

const AVATAR_URL_PLACEHOLDER = 'https://cdn.discordapp.com/avatars/123456789/avatar.png';

function webhookUrlStatus(t: TFunction, replacement: string | null, stored: WebhookConfiguration | null | undefined): string | null {
  if (replacement === '') {
    return t('settings.webhook.webhookUrlRemoved');
  }
  if (replacement !== null) {
    return t('settings.webhook.webhookUrlReplaced');
  }
  return stored?.discordWebhookConfigured === true
    ? t('settings.webhook.webhookUrlConfigured', { suffix: stored.discordWebhookUrlSuffix })
    : null;
}

interface WebhookTest {
  passed: boolean;
  failureBefore: number | null;
}

interface WebhookEvent {
  type: EmbedTemplateType;
  labelKey: string;
}

const WEBHOOK_EVENTS: readonly WebhookEvent[] = [
  { type: 'newTickets', labelKey: 'settings.webhook.notifyNewTickets' },
  { type: 'newPunishments', labelKey: 'settings.webhook.notifyNewPunishments' },
  { type: 'auditLogs', labelKey: 'settings.webhook.notifyAuditLogs' },
];

interface WebhookEventRowProps {
  event: WebhookEvent;
  enabled: boolean;
  template: EditableEmbedTemplate;
  disabled: boolean;
  onEnabledChange: (enabled: boolean) => void;
  onTemplateChange: (template: EditableEmbedTemplate) => void;
}

function WebhookEventRow({ event, enabled, template, disabled, onEnabledChange, onTemplateChange }: WebhookEventRowProps) {
  const { t } = useTranslation();
  const switchId = `webhook-event-${event.type}`;
  const problems = embedTemplateProblems(template);
  const [editing, setEditing] = useState(problems !== null);
  const open = editing || problems !== null;

  return (
    <Collapsible open={open} onOpenChange={(next) => { setEditing(next || problems !== null); }}>
      <div className="flex items-center justify-between gap-3 px-3 py-2">
        <div className="flex items-center gap-3">
          <Switch id={switchId} checked={enabled} onCheckedChange={onEnabledChange} disabled={disabled} />
          <Label htmlFor={switchId}>{t(event.labelKey)}</Label>
        </div>
        <CollapsibleTrigger asChild>
          <Button type="button" variant="ghost" size="sm" aria-expanded={open}>
            {t('settings.webhook.editMessage')}
            <ChevronDown className={open ? 'h-4 w-4 rotate-180 transition-transform' : 'h-4 w-4 transition-transform'} aria-hidden="true" />
          </Button>
        </CollapsibleTrigger>
      </div>
      <CollapsibleContent className="border-t px-3 py-4">
        <EmbedTemplateEditor template={template} templateType={event.type} problems={problems} onChange={onTemplateChange} disabled={disabled} />
      </CollapsibleContent>
    </Collapsible>
  );
}

function webhookTestNeeds({ unsaved, enabled, hasUrl }: { unsaved: boolean; enabled: boolean; hasUrl: boolean }) {
  if (!hasUrl) return 'webhookUrl';
  if (!enabled) return 'webhookOn';
  return unsaved ? 'webhookSaved' : null;
}

export default function WebhookSettings() {
  const { canLoadSettingsData } = usePermissions();
  const { t } = useTranslation();
  const testWebhook = useTestWebhook();
  const saveWebhook = useSaveWebhookSettings();
  const webhookQuery = useWebhookSettings({ enabled: canLoadSettingsData('general') });
  const webhookSettings = webhookQuery.data;
  const canModify = useSettingsPageCanModify();

  const draft = useSettingsDraft({
    snapshot: canModify ? webhookSettings ?? undefined : undefined,
    fallback: webhookDraftOf(webhookSettings?.value ?? null),
    valueOf: (saved: VersionedSettings<WebhookConfiguration>) => webhookDraftOf(saved.value),
    save: async (value, base) =>
      saveWebhook.mutateAsync({ expectedVersion: base.version, value: webhookConfigurationOfDraft(value, base.value) }),
    isValid: isValidWebhookDraft,
  });
  const settings = draft.value;
  const stored = webhookSettings?.value;
  const storedUrlConfigured = stored?.discordWebhookConfigured === true;
  const hasWebhookUrl = settings.replacementWebhookUrl === null
    ? storedUrlConfigured
    : settings.replacementWebhookUrl !== '';

  const testNeeds = webhookTestNeeds({ unsaved: draft.isDirty, enabled: settings.enabled, hasUrl: hasWebhookUrl });

  const [showWebhookUrl, setShowWebhookUrl] = useState(false);
  const check = useCheckOutcome<WebhookTest>(String(webhookSettings?.version));
  const confirmation = useConfirmation();

  const handleInputChange = <K extends keyof WebhookDraft>(field: K, value: WebhookDraft[K]) => {
    draft.update((current) => ({ ...current, [field]: value }));
  };

  const handleNotificationChange = (key: keyof WebhookDraft['notifications'], value: boolean) => {
    draft.update((current) => ({ ...current, notifications: { ...current.notifications, [key]: value } }));
  };

  const handleEmbedTemplateChange = (templateType: EmbedTemplateType, template: EditableEmbedTemplate) => {
    draft.update((current) => ({ ...current, embedTemplates: { ...current.embedTemplates, [templateType]: template } }));
  };

  const lastFailure = stored?.lastDeliveryFailure;
  const testPassed = checkPassed(check.outcome, (result) => result.passed);
  const testFailureReported = check.outcome?.kind === 'result'
    && lastFailure?.event === 'test'
    && lastFailure.failedAt !== check.outcome.result.failureBefore;

  const handleTestWebhook = () => {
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

  const confirmRemoveWebhookUrl = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.webhook.removeWebhookUrlTitle'),
      description: t('settings.webhook.removeWebhookUrlDesc'),
      action: t('settings.webhook.removeWebhookUrl'),
      destructive: true,
    });
    if (confirmed) handleInputChange('replacementWebhookUrl', '');
  };

  const loads = [webhookQuery];
  if (!isSettingsLoadReady(loads)) return <SettingsLoadPlaceholder loads={loads} failureMessage={t('settings.webhook.loadFailed')} />;

  return (
    <SettingsSections>
      <PageForm>
        <SettingsSection>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="space-y-0.5">
              <Label htmlFor="webhook-enabled" className="text-sm font-semibold">
                {t('settings.webhook.enableWebhook')}
              </Label>
              {canModify && testNeeds !== null && <p className="text-label text-muted-foreground">{t(`settings.needs.${testNeeds}`)}</p>}
            </div>
            <div className="flex items-center gap-3">
              {canModify && (
                <CheckButton
                  label={t('settings.webhook.test')}
                  size="sm"
                  pending={testWebhook.isPending}
                  disabled={testNeeds !== null}
                  passed={testPassed}
                  onClick={handleTestWebhook}
                />
              )}
              <Switch
                id="webhook-enabled"
                checked={settings.enabled}
                onCheckedChange={(checked) => handleInputChange('enabled', checked)}
                disabled={!canModify}
              />
            </div>
          </div>

          {testPassed === false && !testFailureReported && <Notice variant="error" announce>{t('settings.webhook.testFailedDesc')}</Notice>}

          {lastFailure !== undefined && (
            <Notice variant="warning">
              {t('settings.webhook.lastFailure', {
                time: formatDate(new Date(lastFailure.failedAt).toISOString()),
                event: t(`settings.webhook.failureEvents.${lastFailure.event}`),
                reason: t(`settings.webhook.failureReasons.${lastFailure.reason}`, { status: lastFailure.httpStatus }),
              })}
            </Notice>
          )}

          <Field label={t('settings.webhook.webhookUrl')} hint={webhookUrlStatus(t, settings.replacementWebhookUrl, stored)}>
            {(control) => (
              <div className={`flex gap-2 ${FIELD_WIDTH.wide}`}>
                <div className="relative flex-1">
                  <Input
                    {...control}
                    type={showWebhookUrl ? 'text' : 'password'}
                    placeholder={WEBHOOK_URL_PLACEHOLDER}
                    value={settings.replacementWebhookUrl ?? ''}
                    maxLength={WEBHOOK_LIMITS.urlLength}
                    onChange={(e) => handleInputChange('replacementWebhookUrl', e.target.value === '' ? null : e.target.value)}
                    disabled={!canModify}
                    className="pr-10"
                  />
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    className="absolute right-0 top-0 h-full px-3"
                    onClick={() => setShowWebhookUrl(!showWebhookUrl)}
                    disabled={!canModify}
                    aria-label={t(showWebhookUrl ? 'settings.webhook.hideUrl' : 'settings.webhook.showUrl')}
                  >
                    {showWebhookUrl ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </Button>
                </div>
                {canModify && storedUrlConfigured && settings.replacementWebhookUrl === null && (
                  <Button type="button" variant="secondary" onClick={() => { void confirmRemoveWebhookUrl(); }}>
                    {t('settings.webhook.removeWebhookUrl')}
                  </Button>
                )}
              </div>
            )}
          </Field>

          <Field
            label={t('settings.webhook.adminRoleId')}
            error={isValidRoleId(settings.discordAdminRoleId) ? null : t('settings.webhook.adminRoleIdInvalid')}
          >
            {(control) => (
              <Input
                {...control}
                placeholder={ADMIN_ROLE_ID_PLACEHOLDER}
                value={settings.discordAdminRoleId}
                onChange={(e) => handleInputChange('discordAdminRoleId', e.target.value)}
                disabled={!canModify}
                className={FIELD_WIDTH.short}
              />
            )}
          </Field>

          <Field label={t('settings.webhook.botName')}>
            {(control) => (
              <Input
                {...control}
                placeholder={DEFAULT_BOT_NAME}
                value={settings.botName}
                maxLength={WEBHOOK_LIMITS.botNameLength}
                onChange={(e) => handleInputChange('botName', e.target.value)}
                disabled={!canModify}
                className={FIELD_WIDTH.text}
              />
            )}
          </Field>

          <Field label={t('settings.webhook.avatarUrl')}>
            {(control) => (
              <Input
                {...control}
                placeholder={AVATAR_URL_PLACEHOLDER}
                value={settings.avatarUrl}
                maxLength={WEBHOOK_LIMITS.avatarUrlLength}
                onChange={(e) => handleInputChange('avatarUrl', e.target.value)}
                disabled={!canModify}
                className={FIELD_WIDTH.wide}
              />
            )}
          </Field>
          {confirmation.dialog}
        </SettingsSection>
      </PageForm>

      <SettingsSection title={t('settings.webhook.notificationTypes')}>
        <div className="divide-y rounded-md border">
          {WEBHOOK_EVENTS.map((event) => (
            <WebhookEventRow
              key={event.type}
              event={event}
              enabled={settings.notifications[event.type]}
              template={settings.embedTemplates[event.type]}
              disabled={!canModify}
              onEnabledChange={(checked) => handleNotificationChange(event.type, checked)}
              onTemplateChange={(template) => handleEmbedTemplateChange(event.type, template)}
            />
          ))}
        </div>
      </SettingsSection>
    </SettingsSections>
  );
}