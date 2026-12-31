import { useTranslation } from 'react-i18next';
import { Redirect } from 'wouter';
import { settingsPagePath } from '@/features/settings/settings-access';
import type { SettingsItemProps } from '@/features/settings/settings-pages';
import { SettingsPageFrame } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { SettingsSaveScope } from '../../save/SettingsSaveScope';
import { EmbedPreview } from './EmbedPreview';
import { EmbedTemplateEditor } from './EmbedTemplateEditor';
import { useWebhookDraft } from './use-webhook-draft';
import { isEmbedTemplateType, type EmbedTemplateType } from './webhook-draft';
import { WEBHOOK_EVENT_LABEL_KEYS } from './webhook-events';

const LIST_PATH = settingsPagePath('webhooks');

function WebhookMessageForm({ event }: { event: EmbedTemplateType }) {
  const { t } = useTranslation();
  const { load, draft } = useWebhookDraft(true);
  const template = draft.value.embedTemplates[event];

  if (!isSettingsLoadReady([load])) return <SettingsLoadPlaceholder loads={[load]} failureMessage={t('settings.webhook.loadFailed')} />;

  return (
    <div className="grid items-start gap-8 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
      <EmbedTemplateEditor
        template={template}
        templateType={event}
        onChange={(update) => {
          draft.update((current) => ({
            ...current,
            embedTemplates: { ...current.embedTemplates, [event]: update(current.embedTemplates[event]) },
          }));
        }}
      />
      <section className="space-y-2 lg:sticky lg:top-20" aria-label={t('settings.webhook.preview')}>
        <h3 className="flex h-7 items-center text-sm font-medium">{t('settings.webhook.preview')}</h3>
        <EmbedPreview template={template} templateType={event} />
      </section>
    </div>
  );
}

export default function WebhookMessageEditor({ item, canModify }: SettingsItemProps) {
  const { t } = useTranslation();
  if (!canModify || !isEmbedTemplateType(item)) return <Redirect to={LIST_PATH} replace />;
  return (
    <SettingsPageFrame title={t(WEBHOOK_EVENT_LABEL_KEYS[item])} back={LIST_PATH} canModify>
      <SettingsSaveScope>
        <WebhookMessageForm event={item} />
      </SettingsSaveScope>
    </SettingsPageFrame>
  );
}
