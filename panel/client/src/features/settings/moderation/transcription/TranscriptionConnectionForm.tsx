import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { acknowledgementRequest, holdsAcknowledgement } from '@/features/settings/moderation/acknowledgements';
import {
  TRANSCRIPTION_MODELS_PATH,
  useRemoveTranscriptionConnection,
  useSaveTranscriptionConnection,
  useTestTranscriptionConnection,
  useUpdateTranscriptionSettings,
  type TranscriptionSettingsState,
  type TranscriptionTestResult,
} from '@/features/settings/moderation/transcription/use-transcription-settings';
import { canSave, draftRequest, environmentMisconfigured, saveRequest } from '@/features/settings/moderation/ai-connection/ai-connection';
import { connectionWrite } from '@/features/settings/moderation/ai-connection/connection-write';
import { languagesText, parsedLanguages } from '@/features/settings/moderation/transcription/transcription-settings';
import { AcknowledgementNotice } from '../ai-connection/AcknowledgementNotice';
import { AiConnectionTestFailure, aiConnectionTestPassed } from '../ai-connection/AiConnectionTestStatus';
import { AiEndpointField } from '../ai-connection/AiEndpointField';
import { AiKeyField } from '../ai-connection/AiKeyField';
import { AiModelPicker } from '../ai-connection/AiModelPicker';
import { AiProviderSelect } from '../ai-connection/AiProviderSelect';
import { useAiProviderDraft } from '../ai-connection/use-ai-provider-draft';
import { useConnectionForm } from '../ai-connection/use-connection-form';
import { useSettingsSaveSource } from '../../save/SettingsSaveScope';
import { transcriptionErrorMessageKey } from './transcription-messages';

const LANGUAGES_MAX_LENGTH = 32;

interface LanguagesEdit {
  providerId: string;
  text: string;
}

export function TranscriptionConnectionForm({ state }: { state: TranscriptionSettingsState }) {
  const { t } = useTranslation();
  const { providerId, draft, edits, changed, choose, edit, reset } = useAiProviderDraft(state);
  const saveConnection = useSaveTranscriptionConnection();
  const updateSettings = useUpdateTranscriptionSettings();
  const removeConnection = useRemoveTranscriptionConnection();
  const testConnection = useTestTranscriptionConnection();
  const [languagesEdit, setLanguagesEdit] = useState<LanguagesEdit | null>(null);
  const [trainingAccepted, setTrainingAccepted] = useState(false);

  const provider = state.providers.find((candidate) => candidate.id === providerId) ?? null;
  const saved = state.connections.find((connection) => connection.provider === providerId) ?? null;
  const savedLanguages = saved?.languages ?? [];
  const typedLanguages = languagesEdit?.providerId === providerId ? languagesEdit.text : null;
  const languages = typedLanguages === null ? savedLanguages : parsedLanguages(typedLanguages);
  const languagesChanged = typedLanguages !== null && languagesText(languages ?? []) !== languagesText(savedLanguages);

  const { managed } = state;
  const configured = managed.provider || managed.apiKey || managed.model || managed.baseUrl;
  const misconfigured = environmentMisconfigured(state.readiness);
  const trainingHeld = holdsAcknowledgement(state.acknowledgements, state.acknowledgementRequirements, 'providerTraining', providerId);
  const needsTraining = provider?.trainsOnDataByDefault === true && !trainingHeld;
  const busy = saveConnection.isPending || removeConnection.isPending || testConnection.isPending || updateSettings.isPending;
  const locked = busy || misconfigured;
  const dirty = changed || languagesChanged;
  const write = connectionWrite({
    connectionChanged: dirty,
    needsAcknowledgement: needsTraining,
    accepted: trainingAccepted,
    connectionExists: saved !== null || managed.provider,
  });
  const complete = write === 'acknowledgement'
    || (draft !== null && canSave(draft) && languages !== null && (!needsTraining || trainingAccepted));
  const request = draft && languages ? { ...draftRequest(draft), languages } : null;
  const form = useConnectionForm<TranscriptionTestResult>({
    tested: [request, draft?.storedKeyApplies],
    reset,
    clearExtras: () => {
      setLanguagesEdit(null);
      setTrainingAccepted(false);
    },
    errorMessageKey: transcriptionErrorMessageKey,
  });
  const testResult = form.outcome?.kind === 'result' ? form.outcome.result : null;
  const resolvedScope = testResult?.resolvedScope ?? (dirty ? null : saved?.resolvedScope ?? null);

  const save = async () => {
    if (draft === null || languages === null) return false;
    const acknowledge = needsTraining
      ? [acknowledgementRequest(state.acknowledgementRequirements, 'providerTraining', draft.provider.id)]
      : [];
    return form.runSave(async () => (write === 'acknowledgement'
      ? updateSettings.mutateAsync({ acknowledge })
      : saveConnection.mutateAsync({ ...saveRequest(draft, edits, true), languages, acknowledge })), 'settings.transcription.saveFailed');
  };

  useSettingsSaveSource({ isDirty: write !== 'none' && !misconfigured, isValid: complete, save, reset: form.resetAll });

  const runTest = async () => {
    if (request !== null) await form.runTest(async () => testConnection.mutateAsync(request));
  };

  return (
    <PageForm className="max-w-md space-y-4">
      <AiProviderSelect
        providers={state.providers}
        value={providerId}
        disabled={busy || configured}
        onChange={(chosen) => {
          form.clearError();
          setTrainingAccepted(false);
          choose(chosen);
        }}
      />

      {draft && (
        <>
          <AiEndpointField
            draft={draft}
            disabled={locked || managed.baseUrl}
            hintKey="settings.transcription.baseUrlHint"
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
            modelsPath={TRANSCRIPTION_MODELS_PATH}
            disabled={locked || managed.model}
            onChange={(model) => {
              edit({ model });
            }}
          />
          <Field
            label={t('settings.transcription.languages')}
            error={languages === null ? t('settings.transcription.error.languageInvalid') : null}
          >
            {(control) => (
              <Input
                {...control}
                value={typedLanguages ?? languagesText(savedLanguages)}
                disabled={locked}
                autoComplete="off"
                spellCheck={false}
                maxLength={LANGUAGES_MAX_LENGTH}
                placeholder={t('settings.transcription.languagesPlaceholder')}
                onChange={(event) => {
                  setLanguagesEdit({ providerId, text: event.target.value });
                }}
              />
            )}
          </Field>

          {provider?.trainsOnDataByDefault === true && (
            <AcknowledgementNotice
              warning={t('settings.transcription.trainingWarning', { provider: provider.displayName })}
              needed={needsTraining}
              accepted={trainingAccepted}
              disabled={locked}
              onAccept={setTrainingAccepted}
            />
          )}
          {resolvedScope !== 'local' && (
            <Notice variant="warning">{t('settings.transcription.publicWarning', { provider: draft.provider.displayName })}</Notice>
          )}

          <AiConnectionTestFailure outcome={form.outcome} errorMessageKey={transcriptionErrorMessageKey} />
          {testResult?.success === true && (
            <p className="text-sm">{t('settings.transcription.heard', { text: testResult.text })}</p>
          )}
        </>
      )}

      {form.errorKey !== null && <Notice variant="error" announce>{t(form.errorKey)}</Notice>}

      {draft && (
        <div className="flex flex-wrap items-center gap-2">
          <CheckButton
            label={t('settings.ai.test')}
            pending={testConnection.isPending}
            disabled={locked || request === null || !canSave(draft)}
            hint={locked || canSave(draft) ? undefined : t('settings.needs.fields')}
            passed={aiConnectionTestPassed(form.outcome, !dirty && (saved?.verifiedAt ?? null) !== null)}
            onClick={() => {
              void runTest();
            }}
          />
          {saved && !configured && (
            <Button type="button" variant="ghost" disabled={busy} onClick={() => {
              void form.runRemove({
                title: t('settings.transcription.removeTitle'),
                description: t('settings.transcription.removeConfirm', { provider: draft.provider.displayName }),
                action: t('settings.ai.remove'),
                destructive: true,
              }, async () => removeConnection.mutateAsync(providerId), 'settings.transcription.removeFailed');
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
