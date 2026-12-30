import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { Notice } from '@/components/ui/Notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import {
  SCREENING_MODELS_PATH,
  useRemoveScreeningConnection,
  useSaveScreeningConnection,
  useScreeningSettings,
  useTestScreeningConnection,
  useUpdateScreeningSettings,
  type ScreeningKindId,
  type ScreeningSettingsState,
  type ScreeningTestResult,
} from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { acknowledgementRequest } from '@/features/settings/moderation/acknowledgements';
import { AI_MODELS_PATH, useAiSettings } from '@/features/settings/moderation/ai-connection/ai';
import { environmentMisconfigured } from '@/features/settings/moderation/ai-connection/ai-connection';
import { connectionWrite } from '@/features/settings/moderation/ai-connection/connection-write';
import {
  hostToAcknowledge,
  SCREENING_PROVIDER_IDS,
  SCREENING_PROVIDER_KINDS,
  screeningConnections,
  screeningDraftComplete,
  screeningInput,
  screeningKindOf,
  screeningProvider,
  screeningScope,
  sharedAiConnection,
  sharedModelDraft,
  type SharedAiConnection,
} from '@/features/settings/moderation/live-moderation/screening/screening-connection';
import { AcknowledgementNotice } from '../../ai-connection/AcknowledgementNotice';
import { AiConnectionTestFailure, aiConnectionTestPassed } from '../../ai-connection/AiConnectionTestStatus';
import { AiEndpointField } from '../../ai-connection/AiEndpointField';
import { AiKeyField } from '../../ai-connection/AiKeyField';
import { AiModelPicker } from '../../ai-connection/AiModelPicker';
import { useAiProviderDraft } from '../../ai-connection/use-ai-provider-draft';
import { useConnectionForm } from '../../ai-connection/use-connection-form';
import { SettingsLoadPlaceholder } from '../../../layout/SettingsSections';
import { SetupLink } from '../../../layout/SetupLink';
import { useSettingsSaveSource } from '../../../save/SettingsSaveScope';
import { ScreeningLimitsFields } from './ScreeningLimitsFields';
import { screeningErrorMessageKey } from './screening-messages';

const KIND_LABELS: Record<ScreeningKindId, string> = {
  none: 'settings.screening.kind.none',
  moderationApi: 'settings.screening.kind.moderationApi',
  guardModel: 'settings.screening.kind.guardModel',
  aiModel: 'settings.screening.kind.aiModel',
};

const KIND_ORDER: readonly ScreeningKindId[] = ['none', ...SCREENING_PROVIDER_KINDS];

interface ScreeningConnectionFormProps {
  state: ScreeningSettingsState;
  shared: SharedAiConnection | null;
}

function ScreeningConnectionForm({ state, shared }: ScreeningConnectionFormProps) {
  const { t } = useTranslation();
  const saveConnection = useSaveScreeningConnection();
  const updateSettings = useUpdateScreeningSettings();
  const removeConnection = useRemoveScreeningConnection();
  const testConnection = useTestScreeningConnection();
  const [acceptedHost, setAcceptedHost] = useState<string | null>(null);

  const providers = SCREENING_PROVIDER_KINDS.map((kind) => screeningProvider(kind, t(KIND_LABELS[kind])));
  const activeKind = state.connection.kind;
  const { providerId, draft, edits, changed, choose, edit, reset } = useAiProviderDraft({
    providers,
    activeProvider: activeKind === 'none' ? null : SCREENING_PROVIDER_IDS[activeKind],
    connections: screeningConnections(state, shared),
  });
  const kind = screeningKindOf(providerId);
  const needsAiProvider = kind === 'aiModel' && shared === null;
  const modelDraft = kind === 'aiModel' ? sharedModelDraft(shared, draft) : draft;
  const { managed } = state;
  const configured = managed.kind || managed.apiKey || managed.baseUrl || managed.model;
  const misconfigured = environmentMisconfigured(state.readiness);
  const busy = saveConnection.isPending || removeConnection.isPending || testConnection.isPending || updateSettings.isPending;
  const locked = busy || misconfigured;
  const ready = screeningDraftComplete(kind, draft);
  const input = screeningInput(kind, draft, edits);
  const form = useConnectionForm<ScreeningTestResult>({
    tested: [input, draft?.storedKeyApplies, draft?.baseUrl, modelDraft?.provider.id],
    reset,
    clearExtras: () => { setAcceptedHost(null); },
    errorMessageKey: screeningErrorMessageKey,
  });
  const testResult = form.outcome?.kind === 'result' ? form.outcome.result : null;
  const sharedScope = kind === 'aiModel' ? shared?.connection.resolvedScope ?? null : null;
  const address = { kind, baseUrl: draft?.baseUrl ?? '', testedScope: testResult?.resolvedScope ?? sharedScope };
  const unconfirmedHost = hostToAcknowledge(state, address);
  const needsAcknowledgement = unconfirmedHost !== null;
  const accepted = needsAcknowledgement && acceptedHost === unconfirmedHost;
  const write = connectionWrite({ connectionChanged: changed, needsAcknowledgement, accepted, connectionExists: activeKind !== 'none' });

  const save = async () => {
    const acknowledge = unconfirmedHost === null
      ? []
      : [acknowledgementRequest(state.acknowledgementRequirements, 'publicScreening', unconfirmedHost)];
    return form.runSave(async () => (write === 'acknowledgement'
      ? updateSettings.mutateAsync({ acknowledge })
      : saveConnection.mutateAsync({ input, acknowledge })), 'settings.screening.saveFailed');
  };

  useSettingsSaveSource({
    isDirty: write !== 'none' && !misconfigured,
    isValid: write === 'acknowledgement' || (ready && (!needsAcknowledgement || accepted)),
    save,
    reset: form.resetAll,
    waitsFor: needsAiProvider ? 'ai-moderation' : undefined,
  });

  return (
    <PageForm className="max-w-md space-y-4">
      {configured && <Notice variant="info">{t('settings.screening.managed')}</Notice>}
      <Field
        label={t('settings.screening.kind.label')}
        hint={needsAiProvider && <SetupLink page="ai-moderation">{t('settings.needs.aiProvider')}</SetupLink>}
      >
        {(control) => (
          <Select
            value={kind}
            disabled={busy || configured}
            onValueChange={(chosen) => {
              const next = KIND_ORDER.find((candidate) => candidate === chosen);
              if (next === undefined) return;
              form.clearError();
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

      {draft && modelDraft && (
        <>
          <AiEndpointField
            draft={draft}
            disabled={locked || managed.baseUrl}
            onChange={(baseUrl) => {
              edit({ baseUrl });
            }}
          />
          {kind !== 'aiModel' && (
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
          )}
          {kind !== 'moderationApi' && (
            <AiModelPicker
              key={`model-${providerId}`}
              draft={modelDraft}
              modelsPath={kind === 'aiModel' ? AI_MODELS_PATH : SCREENING_MODELS_PATH}
              disabled={locked || managed.model}
              onChange={(model) => {
                edit({ model });
              }}
            />
          )}
          {screeningScope(state, address) !== 'local' && (
            <AcknowledgementNotice
              warning={t('settings.screening.publicWarning')}
              needed={needsAcknowledgement}
              accepted={accepted}
              disabled={locked}
              onAccept={(checked) => {
                setAcceptedHost(checked ? unconfirmedHost : null);
              }}
            />
          )}
          <AiConnectionTestFailure outcome={form.outcome} errorMessageKey={screeningErrorMessageKey} />
        </>
      )}

      {form.errorKey !== null && <Notice variant="error" announce>{t(form.errorKey)}</Notice>}

      {draft && (
        <div className="flex flex-wrap items-center gap-2">
          <CheckButton
            label={t('settings.ai.test')}
            pending={testConnection.isPending}
            disabled={locked || !ready}
            hint={locked || ready || needsAiProvider ? undefined : t('settings.needs.fields')}
            passed={aiConnectionTestPassed(form.outcome, !changed && state.connection.verifiedAt !== null)}
            onClick={() => {
              void form.runTest(async () => testConnection.mutateAsync(input));
            }}
          />
          {activeKind !== 'none' && !configured && (
            <Button type="button" variant="ghost" disabled={busy} onClick={() => {
              void form.runRemove({
                title: t('settings.screening.removeTitle'),
                description: t('settings.screening.removeConfirm'),
                action: t('settings.ai.remove'),
                destructive: true,
              }, async () => removeConnection.mutateAsync(undefined), 'settings.screening.removeFailed');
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

export function ScreeningConnectionSettings() {
  const load = useScreeningSettings(true);
  const ai = useAiSettings(true);
  if (load.data === undefined || ai.data === undefined) return <SettingsLoadPlaceholder loads={[load, ai]} />;
  return <ScreeningConnectionForm state={load.data} shared={sharedAiConnection(ai.data)} />;
}

export function ScreeningLimits() {
  const { data } = useScreeningSettings(true);
  if (data === undefined || data.connection.kind === 'none') return null;
  return <ScreeningLimitsFields settings={data} />;
}
