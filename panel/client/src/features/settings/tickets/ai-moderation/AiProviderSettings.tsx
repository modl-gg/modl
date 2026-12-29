import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Notice } from '@/components/ui/Notice';
import { useBeforeContinue, useContinueGateActive, useContinueReady } from '@/features/setup/use-before-continue';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import {
  useAiSettings,
  useAiStatus,
  useRemoveAiConnection,
  useSaveAiConnection,
  useTestAiConnection,
  type AiSettingsState,
  type AiTestResult,
} from '@/features/settings/moderation/ai-connection/ai';
import { canSave, draftRequest, environmentMisconfigured, saveRequest } from '@/features/settings/moderation/ai-connection/ai-connection';
import { AiConnectionTestFailure, aiConnectionTestPassed } from '../../moderation/ai-connection/AiConnectionTestStatus';
import { AiEndpointField } from '../../moderation/ai-connection/AiEndpointField';
import { AiHealthBanner } from './AiHealthBanner';
import { AiKeyField } from '../../moderation/ai-connection/AiKeyField';
import { AiLimitsFields } from './AiLimitsFields';
import { AiModelPicker } from '../../moderation/ai-connection/AiModelPicker';
import { AiProviderSelect } from '../../moderation/ai-connection/AiProviderSelect';
import { aiErrorMessageKey, READINESS_MESSAGES } from '../../moderation/ai-connection/ai-messages';
import { useAiProviderDraft } from '../../moderation/ai-connection/use-ai-provider-draft';
import { useConnectionForm } from '../../moderation/ai-connection/use-connection-form';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { useSettingsSaveSource } from '../../save/SettingsSaveScope';

function AiConnectionForm({ state }: { state: AiSettingsState }) {
  const { t } = useTranslation();
  const { providerId, draft, edits, changed, choose, edit, reset } = useAiProviderDraft(state);
  const saveConnection = useSaveAiConnection();
  const removeConnection = useRemoveAiConnection();
  const testConnection = useTestAiConnection();

  const { managed } = state;
  const configured = managed.provider || managed.apiKey || managed.model || managed.baseUrl;
  const misconfigured = environmentMisconfigured(state.readiness);
  const busy = saveConnection.isPending || removeConnection.isPending || testConnection.isPending;
  const locked = busy || misconfigured;
  const complete = draft !== null && canSave(draft);
  const request = draft ? draftRequest(draft) : null;
  const form = useConnectionForm<AiTestResult>({ tested: [request, draft?.storedKeyApplies], reset, errorMessageKey: aiErrorMessageKey });

  const save = async () => (draft === null
    ? false
    : form.runSave(async () => saveConnection.mutateAsync(saveRequest(draft, edits, true)), 'settings.ai.saveFailed'));

  useContinueReady(changed ? complete : state.activeProvider !== null);

  useSettingsSaveSource({ isDirty: changed && !misconfigured, isValid: complete, save, reset: form.resetAll });

  useBeforeContinue(async () => !changed || (complete && await save()));

  return (
    <PageForm className="max-w-md space-y-4">
      <AiProviderSelect
        providers={state.providers}
        value={providerId}
        disabled={busy || configured}
        onChange={(chosen) => {
          form.clearError();
          choose(chosen);
        }}
      />

      {draft && (
        <>
          <AiEndpointField
            draft={draft}
            disabled={locked || managed.baseUrl}
            onChange={(baseUrl) => {
              edit({ baseUrl });
            }}
          />
          <AiKeyField
            key={providerId}
            draft={draft}
            disabled={locked || managed.apiKey}
            onChange={(apiKey) => {
              edit({ apiKey, clearKey: false });
            }}
            onClear={() => {
              edit({ apiKey: '', clearKey: true });
            }}
          />
          <AiModelPicker
            key={`model-${providerId}`}
            draft={draft}
            disabled={locked || managed.model}
            onChange={(model) => {
              edit({ model });
            }}
          />
          <AiConnectionTestFailure outcome={form.outcome} />
        </>
      )}

      {form.errorKey !== null && <Notice variant="error" announce>{t(form.errorKey)}</Notice>}

      {draft && request && (
        <div className="flex flex-wrap items-center gap-2">
          <CheckButton
            label={t('settings.ai.test')}
            pending={testConnection.isPending}
            disabled={locked || !complete}
            passed={aiConnectionTestPassed(form.outcome, !draft.dirty && (draft.saved?.verifiedAt ?? null) !== null)}
            onClick={() => {
              void form.runTest(async () => testConnection.mutateAsync(request));
            }}
          />
          {draft.saved && !configured && (
            <Button type="button" variant="ghost" disabled={busy} onClick={() => {
              void form.runRemove({
                title: t('settings.ai.removeTitle'),
                description: t('settings.ai.removeConfirm', { provider: draft.provider.displayName }),
                action: t('settings.ai.remove'),
                destructive: true,
              }, async () => removeConnection.mutateAsync(providerId), 'settings.ai.removeFailed');
            }}>
              {t('settings.ai.remove')}
            </Button>
          )}
        </div>
      )}
      {form.dialog}
    </PageForm>
  );
}

function OwnerSettings({ showLimits }: { showLimits: boolean }) {
  const { t } = useTranslation();
  const settings = useAiSettings(true);
  const state = settings.data;

  if (state === undefined) return <SettingsLoadPlaceholder loads={[settings]} failureMessage={t('settings.ai.loadFailed')} />;

  return (
    <>
      <AiHealthBanner state={state} />
      <AiConnectionForm state={state} />
      {showLimits && <AiLimitsFields settings={state} />}
    </>
  );
}

function ViewerStatus() {
  const { t } = useTranslation();
  const load = useAiStatus(true);
  const status = load.data;

  if (status === undefined) return <SettingsLoadPlaceholder loads={[load]} failureMessage={t('settings.ai.loadFailed')} />;

  return status.readiness === 'ready' ? (
    <Notice variant="success">
      {t('settings.ai.statusReady', { provider: status.providerName ?? '', model: status.model ?? '' })}
    </Notice>
  ) : (
    <Notice variant="warning">{t(READINESS_MESSAGES[status.readiness])}</Notice>
  );
}

export function AiProviderSettings({ showLimits = true }: { showLimits?: boolean }) {
  const { t } = useTranslation();
  const { hasPermission, isSuperAdmin } = usePermissions();

  const insideSetup = useContinueGateActive();

  if (!isSuperAdmin && !hasPermission(PERMISSIONS.ADMIN_SETTINGS_VIEW)) return null;

  return (
    <section className="space-y-4" aria-label={t('settings.ai.title')}>
      {!insideSetup && <h3 className="text-label font-semibold">{t('settings.ai.title')}</h3>}
      {isSuperAdmin ? <OwnerSettings showLimits={showLimits} /> : <ViewerStatus />}
    </section>
  );
}
