import { usePermissions } from '@/app/session/use-permissions';
import { useSaveWebhookSettings, useWebhookSettings, type WebhookConfiguration } from '@/features/settings/general/webhooks/webhook-settings';
import type { VersionedSettings } from '@/features/settings/save/versioned-settings';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { isValidWebhookDraft, webhookConfigurationOfDraft, webhookDraftOf } from './webhook-draft';

export function useWebhookDraft(canModify: boolean) {
  const { canLoadSettingsData } = usePermissions();
  const load = useWebhookSettings({ enabled: canLoadSettingsData('general') });
  const saveWebhook = useSaveWebhookSettings();
  const draft = useSettingsDraft({
    snapshot: canModify ? load.data ?? undefined : undefined,
    fallback: webhookDraftOf(load.data?.value ?? null),
    valueOf: (saved: VersionedSettings<WebhookConfiguration>) => webhookDraftOf(saved.value),
    save: async (value, base) =>
      saveWebhook.mutateAsync({ expectedVersion: base.version, value: webhookConfigurationOfDraft(value, base.value) }),
    isValid: isValidWebhookDraft,
  });
  return { load, draft };
}
