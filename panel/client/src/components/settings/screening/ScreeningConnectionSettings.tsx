import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/action-form';
import { Button } from '@/components/ui/button';
import { CheckButton } from '@/components/ui/check-button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Notice } from '@/components/ui/notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { useCheckOutcome } from '@/hooks/use-check-outcome';
import {
  classifyScreeningSaveFailure,
  useRemoveScreeningConnection,
  useSaveScreeningConnection,
  useScreeningSettings,
  useTestScreeningConnection,
  type ScreeningConnectionInput,
  type ScreeningKindId,
  type ScreeningSaveErrorId,
  type ScreeningSettingsState,
  type ScreeningTestResult,
} from '@/hooks/data/screening-settings';
import { normalizedBaseUrl } from '@/lib/ai-connection';
import { aiErrorMessageKey } from '../ai-connection/ai-messages';
import { AiConnectionTestFailure, aiConnectionTestPassed } from '../ai-connection/AiConnectionTestStatus';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { useSettingsSaveSource } from '../save/settings-save-scope';

const URL_MAX_LENGTH = 2048;
const KEY_MAX_LENGTH = 512;
const MODEL_MAX_LENGTH = 200;

const KIND_LABELS: Record<ScreeningKindId, string> = {
  none: 'settings.screening.kind.none',
  moderationApi: 'settings.screening.kind.moderationApi',
  guardModel: 'settings.screening.kind.guardModel',
};

const KIND_ORDER: readonly ScreeningKindId[] = ['none', 'moderationApi', 'guardModel'];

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

interface ScreeningDraft {
  kind: ScreeningKindId;
  moderationApiKey: string;
  guardBaseUrl: string;
  guardKey: string;
  guardModel: string;
}

function savedDraft({ connection }: ScreeningSettingsState): ScreeningDraft {
  return {
    kind: connection.kind,
    moderationApiKey: '',
    guardBaseUrl: connection.guardBaseUrl,
    guardKey: '',
    guardModel: connection.guardModel ?? '',
  };
}

function sameDraft(left: ScreeningDraft, right: ScreeningDraft): boolean {
  return left.kind === right.kind && left.moderationApiKey === right.moderationApiKey && left.guardKey === right.guardKey
    && normalizedBaseUrl(left.guardBaseUrl) === normalizedBaseUrl(right.guardBaseUrl) && left.guardModel.trim() === right.guardModel.trim();
}

function guardKeyApplies(draft: ScreeningDraft, state: ScreeningSettingsState): boolean {
  return state.connection.hasGuardKey && normalizedBaseUrl(draft.guardBaseUrl) === normalizedBaseUrl(state.connection.guardBaseUrl);
}

function complete(draft: ScreeningDraft, state: ScreeningSettingsState): boolean {
  switch (draft.kind) {
    case 'none':
      return true;
    case 'moderationApi':
      return draft.moderationApiKey.trim() !== '' || state.connection.hasModerationApiKey;
    case 'guardModel':
      return draft.guardBaseUrl.trim() !== '' && draft.guardModel.trim() !== '';
  }
}

function inputOf(draft: ScreeningDraft): ScreeningConnectionInput {
  const input: ScreeningConnectionInput = { kind: draft.kind };
  if (draft.moderationApiKey.trim() !== '') input.moderationApiKey = draft.moderationApiKey.trim();
  if (draft.kind === 'guardModel') {
    input.guardBaseUrl = draft.guardBaseUrl.trim();
    input.guardModel = draft.guardModel.trim();
    if (draft.guardKey.trim() !== '') input.guardKey = draft.guardKey.trim();
  }
  return input;
}

function ScreeningConnectionForm({ state }: { state: ScreeningSettingsState }) {
  const { t } = useTranslation();
  const saveConnection = useSaveScreeningConnection();
  const removeConnection = useRemoveScreeningConnection();
  const testConnection = useTestScreeningConnection();
  const [edited, setEdited] = useState<ScreeningDraft | null>(null);
  const [errorKey, setErrorKey] = useState<string | null>(null);

  const saved = savedDraft(state);
  const draft = edited ?? saved;
  const dirty = !sameDraft(draft, saved);
  const { managed } = state;
  const isManaged = managed.kind || managed.apiKey || managed.baseUrl || managed.model;
  const busy = saveConnection.isPending || removeConnection.isPending || testConnection.isPending;
  const locked = busy || isManaged;
  const ready = complete(draft, state);
  const input = inputOf(draft);
  const check = useCheckOutcome<ScreeningTestResult>(JSON.stringify(input));
  const testResult = check.outcome?.kind === 'result' ? check.outcome.result : null;
  const resolvedScope = testResult?.resolvedScope ?? (dirty ? null : state.connection.resolvedScope);

  const change = (update: Partial<ScreeningDraft>) => {
    setEdited({ ...draft, ...update });
  };

  const save = async (): Promise<boolean> => {
    setErrorKey(null);
    try {
      await saveConnection.mutateAsync(input);
      setEdited(null);
      return true;
    } catch (error) {
      setErrorKey(screeningErrorMessageKey(error, 'settings.screening.saveFailed'));
      return false;
    }
  };

  useSettingsSaveSource({ isDirty: dirty && !isManaged, isValid: ready, save, reset: () => { setEdited(null); } });

  const runTest = async () => {
    setErrorKey(null);
    await check.run(async () => testConnection.mutateAsync(input));
  };

  const remove = async () => {
    setErrorKey(null);
    try {
      await removeConnection.mutateAsync(undefined);
      setEdited(null);
    } catch (error) {
      setErrorKey(screeningErrorMessageKey(error, 'settings.screening.removeFailed'));
    }
  };

  return (
    <PageForm className="max-w-md space-y-4">
      {isManaged && <Notice variant="info">{t('settings.screening.managed')}</Notice>}
      <Field label={t('settings.screening.kind.label')}>
        {(control) => (
          <Select
            value={draft.kind}
            disabled={locked}
            onValueChange={(kind) => {
              const chosen = KIND_ORDER.find((candidate) => candidate === kind);
              if (chosen !== undefined) change({ kind: chosen });
            }}
          >
            <SelectTrigger {...control}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {KIND_ORDER.map((kind) => <SelectItem key={kind} value={kind}>{t(KIND_LABELS[kind])}</SelectItem>)}
            </SelectContent>
          </Select>
        )}
      </Field>

      {draft.kind === 'moderationApi' && (
        <Field label={t('settings.ai.apiKey')}>
          {(control) => (
            <Input
              {...control}
              type="password"
              value={draft.moderationApiKey}
              disabled={locked}
              autoComplete="off"
              spellCheck={false}
              maxLength={KEY_MAX_LENGTH}
              placeholder={state.connection.hasModerationApiKey ? t('settings.ai.apiKeySavedPlaceholder') : t('settings.ai.apiKeyPlaceholder')}
              onChange={(event) => {
                change({ moderationApiKey: event.target.value });
              }}
            />
          )}
        </Field>
      )}

      {draft.kind === 'guardModel' && (
        <>
          <Field label={t('settings.ai.baseUrl')}>
            {(control) => (
              <Input
                {...control}
                value={draft.guardBaseUrl}
                disabled={locked}
                autoComplete="off"
                spellCheck={false}
                maxLength={URL_MAX_LENGTH}
                onChange={(event) => {
                  change({ guardBaseUrl: event.target.value });
                }}
              />
            )}
          </Field>
          <Field label={t('settings.ai.apiKeyOptional')}>
            {(control) => (
              <Input
                {...control}
                type="password"
                value={draft.guardKey}
                disabled={locked}
                autoComplete="off"
                spellCheck={false}
                maxLength={KEY_MAX_LENGTH}
                placeholder={guardKeyApplies(draft, state) ? t('settings.ai.apiKeySavedPlaceholder') : t('settings.ai.apiKeyPlaceholder')}
                onChange={(event) => {
                  change({ guardKey: event.target.value });
                }}
              />
            )}
          </Field>
          <Field label={t('settings.ai.model')}>
            {(control) => (
              <Input
                {...control}
                value={draft.guardModel}
                disabled={locked}
                autoComplete="off"
                spellCheck={false}
                maxLength={MODEL_MAX_LENGTH}
                onChange={(event) => {
                  change({ guardModel: event.target.value });
                }}
              />
            )}
          </Field>
        </>
      )}

      {resolvedScope === 'public' && draft.kind !== 'none' && <Notice variant="warning">{t('settings.screening.publicWarning')}</Notice>}
      <AiConnectionTestFailure outcome={check.outcome} errorMessageKey={screeningErrorMessageKey} />
      {errorKey !== null && <Notice variant="error" announce>{t(errorKey)}</Notice>}

      {draft.kind !== 'none' && (
        <div className="flex flex-wrap items-center gap-2">
          <CheckButton
            label={t('settings.ai.test')}
            pending={testConnection.isPending}
            disabled={locked || !ready}
            passed={aiConnectionTestPassed(check.outcome, !dirty && state.connection.verifiedAt !== null)}
            onClick={() => {
              void runTest();
            }}
          />
          {state.connection.kind !== 'none' && !isManaged && (
            <Button type="button" variant="ghost" disabled={busy} onClick={() => { void remove(); }}>
              {t('settings.ai.remove')}
            </Button>
          )}
        </div>
      )}
    </PageForm>
  );
}

export function ScreeningConnectionSettings() {
  const load = useScreeningSettings(true);
  if (load.data === undefined) return <SettingsLoadPlaceholder loads={[load]} />;
  return <ScreeningConnectionForm state={load.data} />;
}
