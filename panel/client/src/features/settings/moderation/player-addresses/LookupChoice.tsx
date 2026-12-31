import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { checkPassed, useCheckOutcome } from '@/features/settings/save/use-check-outcome';
import {
  KEYED_IP_LOOKUP_PROVIDERS,
  KEYLESS_IP_LOOKUP_PROVIDER,
  isKeyedProvider,
  isProviderId,
  useRemovePlayerAddressKey,
  useSavePlayerAddressKey,
  useTestPlayerAddressLookup,
  useUpdatePlayerAddressSettings,
  type IpLookupProviderId,
  type KeyedIpLookupProviderId,
  type LookupTestRequest,
  type LookupTestResult as LookupTestResultData,
  type PlayerAddressSettings,
} from '@/features/settings/moderation/player-addresses/player-addresses';
import { LookupTestResult } from './LookupTestResult';
import { LOOKUP_PROVIDER_NAMES, LOOKUP_PROVIDER_SIGN_UP } from './lookup-providers';
import { usePlayerAddressFailureMessage, usePlayerAddressFailureToast } from './use-player-address-failure';
import { FIELD_WIDTH } from '../../layout/SettingsSections';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { useBeforeContinue, useContinueReady } from '@/features/setup/use-before-continue';

const NO_LOOKUPS = 'off';
type LookupSelection = typeof NO_LOOKUPS | IpLookupProviderId;

const KEY_MAX_LENGTH = 256;

function isLookupSelection(value: string): value is LookupSelection {
  return value === NO_LOOKUPS || isProviderId(value);
}

function useLookupTest(request: LookupTestRequest) {
  const test = useTestPlayerAddressLookup();
  const check = useCheckOutcome<LookupTestResultData>(JSON.stringify(request));
  return {
    request,
    outcome: check.outcome,
    pending: test.isPending,
    run: () => { void check.run(async () => test.mutateAsync(request)); },
  };
}

type LookupTest = ReturnType<typeof useLookupTest>;

function LookupTestButton({ lookupTest, disabled }: { lookupTest: LookupTest; disabled: boolean }) {
  const { t } = useTranslation();
  return (
    <CheckButton
      label={t('settings.playerAddresses.test')}
      pending={lookupTest.pending}
      disabled={disabled}
      passed={checkPassed(lookupTest.outcome, (result) => result.outcome === 'working')}
      onClick={lookupTest.run}
    />
  );
}

function LookupTestFeedback({ lookupTest }: { lookupTest: LookupTest }) {
  const { t } = useTranslation();
  const { outcome } = lookupTest;
  if (outcome === null) return null;
  if (outcome.kind === 'error') return <Notice variant="error" announce>{t('settings.playerAddresses.testFailed')}</Notice>;
  return <LookupTestResult result={outcome.result} provider={lookupTest.request.provider} />;
}

interface LookupDraft {
  selection: LookupSelection | null;
  key: string;
}

function lookupDraftOf(settings: PlayerAddressSettings): LookupDraft {
  return { selection: settings.provider ?? (settings.lookupChoicePending ? null : NO_LOOKUPS), key: '' };
}

function hasStoredKey(settings: PlayerAddressSettings, provider: KeyedIpLookupProviderId): boolean {
  return settings.providersWithKeys.includes(provider);
}

function isCompleteChoice({ selection, key }: LookupDraft, settings: PlayerAddressSettings): boolean {
  if (selection === null) return false;
  return selection === NO_LOOKUPS || !isKeyedProvider(selection) || hasStoredKey(settings, selection) || key.trim() !== '';
}

function useLookupDraft(settings: PlayerAddressSettings) {
  const update = useUpdatePlayerAddressSettings();
  const saveKey = useSavePlayerAddressKey();
  const describeFailure = usePlayerAddressFailureMessage();
  return useSettingsDraft({
    snapshot: settings,
    fallback: lookupDraftOf(settings),
    valueOf: lookupDraftOf,
    isValid: (draft) => isCompleteChoice(draft, settings),
    describeRejection: describeFailure,
    save: async ({ selection, key }) => {
      if (selection === null) return null;
      if (selection === NO_LOOKUPS) return update.mutateAsync({ provider: null });
      const typedKey = key.trim();
      if (!isKeyedProvider(selection) || typedKey === '') return update.mutateAsync({ provider: selection });
      const withKey = await saveKey.mutateAsync({ provider: selection, apiKey: typedKey });
      return withKey.provider === selection ? withKey : update.mutateAsync({ provider: selection });
    },
  });
}

interface ProviderKeyRowProps {
  provider: KeyedIpLookupProviderId;
  hasKey: boolean;
  typedKey: string;
  onKeyChange: (key: string) => void;
}

function ProviderKeyRow({ provider, hasKey, typedKey, onKeyChange }: ProviderKeyRowProps) {
  const { t } = useTranslation();
  const removeKey = useRemovePlayerAddressKey();
  const showFailure = usePlayerAddressFailureToast();
  const confirmation = useConfirmation();
  const trimmedKey = typedKey.trim();
  const lookupTest = useLookupTest(trimmedKey.length > 0 ? { provider, apiKey: trimmedKey } : { provider });

  const confirmRemoveKey = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.playerAddresses.removeKeyTitle'),
      description: t('settings.playerAddresses.removeKeyDesc', { provider: LOOKUP_PROVIDER_NAMES[provider] }),
      action: t('settings.playerAddresses.removeKey'),
      destructive: true,
    });
    if (confirmed) removeKey.mutate(provider, { onError: showFailure });
  };

  const keyMissing = !hasKey && trimmedKey.length === 0;

  return (
    <PageForm className="space-y-2">
      <Field label={t('settings.playerAddresses.keyLabel')} hint={keyMissing ? t('settings.needs.fields') : undefined}>
        {(control) => (
          <div className="flex max-w-xl flex-wrap gap-2">
            <Input
              {...control}
              type="password"
              className="min-w-0 flex-1 basis-56"
              value={typedKey}
              autoComplete="off"
              spellCheck={false}
              maxLength={KEY_MAX_LENGTH}
              placeholder={hasKey ? t('settings.playerAddresses.keyPlaceholder') : undefined}
              onChange={(event) => {
                onKeyChange(event.target.value);
              }}
            />
            <LookupTestButton lookupTest={lookupTest} disabled={keyMissing} />
            {hasKey && (
              <Button type="button" variant="ghost" disabled={removeKey.isPending} onClick={() => { void confirmRemoveKey(); }}>
                {t('settings.playerAddresses.removeKey')}
              </Button>
            )}
          </div>
        )}
      </Field>
      <a
        href={LOOKUP_PROVIDER_SIGN_UP[provider]}
        target="_blank"
        rel="noopener noreferrer"
        className="inline-block text-xs text-primary hover:underline"
      >
        {t('settings.playerAddresses.getKey')}
      </a>
      <LookupTestFeedback lookupTest={lookupTest} />
      {confirmation.dialog}
    </PageForm>
  );
}

function KeylessTest() {
  const lookupTest = useLookupTest({ provider: KEYLESS_IP_LOOKUP_PROVIDER });
  return (
    <div className="space-y-2">
      <LookupTestButton lookupTest={lookupTest} disabled={false} />
      <LookupTestFeedback lookupTest={lookupTest} />
    </div>
  );
}

export function LookupChoice({ settings }: { settings: PlayerAddressSettings }) {
  const { t } = useTranslation();
  const draft = useLookupDraft(settings);
  const { selection, key } = draft.value;
  const provider = selection === NO_LOOKUPS ? null : selection;

  useContinueReady(draft.isDirty ? draft.isValid : !settings.lookupChoicePending);
  useBeforeContinue(async () => (draft.isDirty ? draft.save() : true));

  return (
    <div className="space-y-4">
      <Field
        label={t('settings.playerAddresses.choiceTitle')}
        hint={provider === KEYLESS_IP_LOOKUP_PROVIDER ? t('settings.playerAddresses.keylessLimit') : undefined}
      >
        {(control) => (
          <Select
            value={selection ?? ''}
            onValueChange={(value) => {
              if (isLookupSelection(value)) draft.update({ selection: value, key: '' });
            }}
          >
            <SelectTrigger {...control} className={FIELD_WIDTH.text}>
              <SelectValue placeholder={t('settings.playerAddresses.providerPlaceholder')} />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={NO_LOOKUPS}>{t('settings.playerAddresses.choiceOff')}</SelectItem>
              <SelectItem value={KEYLESS_IP_LOOKUP_PROVIDER}>{t('settings.playerAddresses.choiceKeyless')}</SelectItem>
              {KEYED_IP_LOOKUP_PROVIDERS.map((keyed) => (
                <SelectItem key={keyed} value={keyed}>{LOOKUP_PROVIDER_NAMES[keyed]}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
      </Field>
      {provider === KEYLESS_IP_LOOKUP_PROVIDER && <KeylessTest />}
      {provider !== null && isKeyedProvider(provider) && (
        <ProviderKeyRow
          key={provider}
          provider={provider}
          hasKey={hasStoredKey(settings, provider)}
          typedKey={key}
          onKeyChange={(typed) => { draft.update((current) => ({ ...current, key: typed })); }}
        />
      )}
      {provider !== null && <p className="text-label text-muted-foreground">{t('settings.playerAddresses.thirdPartyNote')}</p>}
    </div>
  );
}
