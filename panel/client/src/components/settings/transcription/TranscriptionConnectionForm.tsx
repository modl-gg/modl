import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/action-form';
import { Button } from '@/components/ui/button';
import { CheckButton } from '@/components/ui/check-button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Notice } from '@/components/ui/notice';
import { useCheckOutcome } from '@/hooks/use-check-outcome';
import { useConfirmation } from '@/hooks/use-confirmation';
import { acknowledgementRequest, holdsAcknowledgement } from '@/hooks/data/acknowledgements';
import {
  TRANSCRIPTION_MODELS_PATH,
  useRemoveTranscriptionConnection,
  useSaveTranscriptionConnection,
  useTestTranscriptionConnection,
  useUpdateTranscriptionSettings,
  type TranscriptionSettingsState,
  type TranscriptionTestResult,
} from '@/hooks/data/transcription-settings';
import { canSave, draftRequest, environmentMisconfigured, saveRequest } from '@/lib/ai-connection';
import { languagesText, parsedLanguages, transcriptionConnectionWrite } from '@/lib/transcription-settings';
import { AiConnectionTestFailure, aiConnectionTestPassed } from '../ai-connection/AiConnectionTestStatus';
import { AiEndpointField } from '../ai-connection/AiEndpointField';
import { AiKeyField } from '../ai-connection/AiKeyField';
import { AiModelPicker } from '../ai-connection/AiModelPicker';
import { AiProviderSelect } from '../ai-connection/AiProviderSelect';
import { useAiProviderDraft } from '../ai-connection/use-ai-provider-draft';
import { useSettingsSaveSource } from '../save/settings-save-scope';
import { transcriptionErrorMessageKey } from './transcription-messages';

const LANGUAGES_MAX_LENGTH = 32;

interface LanguagesEdit {
  providerId: string;
  text: string;
}

export function TranscriptionConnectionForm({ state }: { state: TranscriptionSettingsState }) {
  const { t } = useTranslation();
  const trainingId = useId();
  const { providerId, draft, edits, changed, choose, edit, reset } = useAiProviderDraft(state);
  const saveConnection = useSaveTranscriptionConnection();
  const updateSettings = useUpdateTranscriptionSettings();
  const removeConnection = useRemoveTranscriptionConnection();
  const testConnection = useTestTranscriptionConnection();
  const confirmation = useConfirmation();
  const [errorKey, setErrorKey] = useState<string | null>(null);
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
  const write = transcriptionConnectionWrite({
    connectionChanged: dirty,
    needsTraining,
    trainingAccepted,
    connectionExists: saved !== null || managed.provider,
  });
  const complete = write === 'acknowledgement'
    || (draft !== null && canSave(draft) && languages !== null && (!needsTraining || trainingAccepted));
  const request = draft && languages ? { ...draftRequest(draft), languages } : null;
  const check = useCheckOutcome<TranscriptionTestResult>(JSON.stringify([request, draft?.storedKeyApplies]));
  const testResult = check.outcome?.kind === 'result' ? check.outcome.result : null;
  const resolvedScope = testResult?.resolvedScope ?? (dirty ? null : saved?.resolvedScope ?? null);

  const resetAll = () => {
    reset();
    setLanguagesEdit(null);
    setTrainingAccepted(false);
  };

  const save = async (): Promise<boolean> => {
    if (!draft || languages === null) return false;
    setErrorKey(null);
    try {
      const acknowledge = needsTraining
        ? [acknowledgementRequest(state.acknowledgementRequirements, 'providerTraining', draft.provider.id)]
        : [];
      if (write === 'acknowledgement') {
        await updateSettings.mutateAsync({ acknowledge });
      } else {
        await saveConnection.mutateAsync({ ...saveRequest(draft, edits, true), languages, acknowledge });
      }
      resetAll();
      return true;
    } catch (error) {
      setErrorKey(transcriptionErrorMessageKey(error, 'settings.transcription.saveFailed'));
      return false;
    }
  };

  useSettingsSaveSource({ isDirty: write !== 'none' && !misconfigured, isValid: complete, save, reset: resetAll });

  const runTest = async () => {
    if (!request) return;
    setErrorKey(null);
    await check.run(async () => testConnection.mutateAsync(request));
  };

  const remove = async () => {
    if (!draft) return;
    const confirmed = await confirmation.confirm({
      title: t('settings.transcription.removeTitle'),
      description: t('settings.transcription.removeConfirm', { provider: draft.provider.displayName }),
      action: t('settings.ai.remove'),
      destructive: true,
    });
    if (!confirmed) return;
    setErrorKey(null);
    try {
      await removeConnection.mutateAsync(providerId);
      resetAll();
    } catch (error) {
      setErrorKey(transcriptionErrorMessageKey(error, 'settings.transcription.removeFailed'));
    }
  };

  return (
    <PageForm className="max-w-md space-y-4">
      <AiProviderSelect
        providers={state.providers}
        value={providerId}
        disabled={busy || configured}
        onChange={(chosen) => {
          setErrorKey(null);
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
            <Notice variant="warning">
              <div className="space-y-2">
                <p>{t('settings.transcription.trainingWarning', { provider: provider.displayName })}</p>
                {!trainingHeld && (
                  <div className="flex items-center gap-2">
                    <Checkbox
                      id={trainingId}
                      checked={trainingAccepted}
                      disabled={locked}
                      onCheckedChange={(checked) => {
                        setTrainingAccepted(checked === true);
                      }}
                    />
                    <Label htmlFor={trainingId} className="font-normal">{t('settings.transcription.trainingAccept')}</Label>
                  </div>
                )}
              </div>
            </Notice>
          )}
          {resolvedScope !== 'local' && (
            <Notice variant="warning">{t('settings.transcription.publicWarning', { provider: draft.provider.displayName })}</Notice>
          )}

          <AiConnectionTestFailure outcome={check.outcome} errorMessageKey={transcriptionErrorMessageKey} />
          {testResult?.success === true && (
            <p className="text-sm">{t('settings.transcription.heard', { text: testResult.text })}</p>
          )}
        </>
      )}

      {errorKey !== null && <Notice variant="error" announce>{t(errorKey)}</Notice>}

      {draft && (
        <div className="flex flex-wrap items-center gap-2">
          <CheckButton
            label={t('settings.ai.test')}
            pending={testConnection.isPending}
            disabled={locked || request === null || !canSave(draft)}
            passed={aiConnectionTestPassed(check.outcome, !dirty && (saved?.verifiedAt ?? null) !== null)}
            onClick={() => {
              void runTest();
            }}
          />
          {saved && !configured && (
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
