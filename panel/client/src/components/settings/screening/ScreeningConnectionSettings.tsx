import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/action-form';
import { Button } from '@/components/ui/button';
import { CheckButton } from '@/components/ui/check-button';
import { Field } from '@/components/ui/field';
import { Notice } from '@/components/ui/notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { useCheckOutcome } from '@/hooks/use-check-outcome';
import { useConfirmation } from '@/hooks/use-confirmation';
import {
  classifyScreeningSaveFailure,
  SCREENING_MODELS_PATH,
  useRemoveScreeningConnection,
  useSaveScreeningConnection,
  useScreeningSettings,
  useTestScreeningConnection,
  type ScreeningKindId,
  type ScreeningSaveErrorId,
  type ScreeningSettingsState,
  type ScreeningTestResult,
} from '@/hooks/data/screening-settings';
import { environmentMisconfigured } from '@/lib/ai-connection';
import {
  SCREENING_PROVIDER_IDS,
  SCREENING_PROVIDER_KINDS,
  screeningConnections,
  screeningDraftComplete,
  screeningInput,
  screeningKindOf,
  screeningProvider,
} from '@/lib/screening-connection';
import { aiErrorMessageKey } from '../ai-connection/ai-messages';
import { AiConnectionTestFailure, aiConnectionTestPassed } from '../ai-connection/AiConnectionTestStatus';
import { AiEndpointField } from '../ai-connection/AiEndpointField';
import { AiKeyField } from '../ai-connection/AiKeyField';
import { AiModelPicker } from '../ai-connection/AiModelPicker';
import { useAiProviderDraft } from '../ai-connection/use-ai-provider-draft';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { useSettingsSaveSource } from '../save/settings-save-scope';

const KIND_LABELS: Record<ScreeningKindId, string> = {
  none: 'settings.screening.kind.none',
  moderationApi: 'settings.screening.kind.moderationApi',
  guardModel: 'settings.screening.kind.guardModel',
};

const KIND_ORDER: readonly ScreeningKindId[] = ['none', ...SCREENING_PROVIDER_KINDS];

const ERROR_MESSAGES: Record<ScreeningSaveErrorId, string> = {
  notReady: 'settings.screening.error.notReady',
  managedByConfig: 'settings.screening.error.managedByConfig',
  limitsInvalid: 'settings.screening.error.limitsInvalid',
  acknowledgementRequired: 'settings.screening.error.acknowledgementRequired',
};

function screeningErrorMessageKey(error: unknown, fallbackKey: string): string {
  const reason = classifyScreeningSaveFailure(error);
  return reason === null ? aiErrorMessageKey(error, fallbackKey) : ERROR_MESSAGES[reason];
}

function ScreeningConnectionForm({ state }: { state: ScreeningSettingsState }) {
  const { t } = useTranslation();
  const saveConnection = useSaveScreeningConnection();
  const removeConnection = useRemoveScreeningConnection();
  const testConnection = useTestScreeningConnection();
  const confirmation = useConfirmation();
  const [errorKey, setErrorKey] = useState<string | null>(null);

  const providers = SCREENING_PROVIDER_KINDS.map((kind) => screeningProvider(kind, t(KIND_LABELS[kind])));
  const activeKind = state.connection.kind;
  const { providerId, draft, edits, changed, choose, edit, reset } = useAiProviderDraft({
    providers,
    activeProvider: activeKind === 'none' ? null : SCREENING_PROVIDER_IDS[activeKind],
    connections: screeningConnections(state),
  });
  const kind = screeningKindOf(providerId);
  const { managed } = state;
  const configured = managed.kind || managed.apiKey || managed.baseUrl || managed.model;
  const misconfigured = environmentMisconfigured(state.readiness);
  const busy = saveConnection.isPending || removeConnection.isPending || testConnection.isPending;
  const locked = busy || misconfigured;
  const ready = screeningDraftComplete(kind, draft);
  const input = screeningInput(kind, draft, edits);
  const check = useCheckOutcome<ScreeningTestResult>(JSON.stringify([input, draft?.storedKeyApplies]));
  const testResult = check.outcome?.kind === 'result' ? check.outcome.result : null;
  const resolvedScope = testResult?.resolvedScope ?? (changed ? null : state.connection.resolvedScope);

  const resetAll = () => {
    reset();
    setErrorKey(null);
  };

  const save = async (): Promise<boolean> => {
    setErrorKey(null);
    try {
      await saveConnection.mutateAsync(input);
      reset();
      return true;
    } catch (error) {
      setErrorKey(screeningErrorMessageKey(error, 'settings.screening.saveFailed'));
      return false;
    }
  };

  useSettingsSaveSource({ isDirty: changed && !misconfigured, isValid: ready, save, reset: resetAll });

  const runTest = async () => {
    setErrorKey(null);
    await check.run(async () => testConnection.mutateAsync(input));
  };

  const remove = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.screening.removeTitle'),
      description: t('settings.screening.removeConfirm'),
      action: t('settings.ai.remove'),
      destructive: true,
    });
    if (!confirmed) return;
    setErrorKey(null);
    try {
      await removeConnection.mutateAsync(undefined);
      reset();
    } catch (error) {
      setErrorKey(screeningErrorMessageKey(error, 'settings.screening.removeFailed'));
    }
  };

  return (
    <PageForm className="max-w-md space-y-4">
      {configured && <Notice variant="info">{t('settings.screening.managed')}</Notice>}
      <Field label={t('settings.screening.kind.label')}>
        {(control) => (
          <Select
            value={kind}
            disabled={busy || configured}
            onValueChange={(chosen) => {
              const next = KIND_ORDER.find((candidate) => candidate === chosen);
              if (next === undefined) return;
              setErrorKey(null);
              choose(next === 'none' ? '' : SCREENING_PROVIDER_IDS[next]);
            }}
          >
            <SelectTrigger {...control}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {KIND_ORDER.map((option) => <SelectItem key={option} value={option}>{t(KIND_LABELS[option])}</SelectItem>)}
            </SelectContent>
          </Select>
        )}
      </Field>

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
          {kind === 'guardModel' && (
            <AiModelPicker
              key={`model-${providerId}`}
              draft={draft}
              modelsPath={SCREENING_MODELS_PATH}
              disabled={locked || managed.model}
              onChange={(model) => {
                edit({ model });
              }}
            />
          )}
          {resolvedScope !== 'local' && <Notice variant="warning">{t('settings.screening.publicWarning')}</Notice>}
          <AiConnectionTestFailure outcome={check.outcome} errorMessageKey={screeningErrorMessageKey} />
        </>
      )}

      {errorKey !== null && <Notice variant="error" announce>{t(errorKey)}</Notice>}

      {draft && (
        <div className="flex flex-wrap items-center gap-2">
          <CheckButton
            label={t('settings.ai.test')}
            pending={testConnection.isPending}
            disabled={locked || !ready}
            passed={aiConnectionTestPassed(check.outcome, !changed && state.connection.verifiedAt !== null)}
            onClick={() => {
              void runTest();
            }}
          />
          {activeKind !== 'none' && !configured && (
            <Button type="button" variant="ghost" disabled={busy} onClick={() => { void remove(); }}>
              {t('settings.ai.remove')}
            </Button>
          )}
        </div>
      )}
      {confirmation.dialog}
    </PageForm>
  );
}

export function ScreeningConnectionSettings() {
  const load = useScreeningSettings(true);
  if (load.data === undefined) return <SettingsLoadPlaceholder loads={[load]} />;
  return <ScreeningConnectionForm state={load.data} />;
}
