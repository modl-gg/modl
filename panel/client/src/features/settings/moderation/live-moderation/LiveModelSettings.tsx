import { useTranslation } from 'react-i18next';
import { useAiSettings, useSaveAiConnection, type AiConnectionInfo, type AiProvider } from '@/features/settings/moderation/ai-connection/ai';
import { draftOf, savedConnectionFor } from '@/features/settings/moderation/ai-connection/ai-connection';
import { EMPTY_LIVE_MODEL, MAX_TOKEN_PRICE, liveModelDraft, liveModelSave, parsedTokenPrice } from '@/features/settings/moderation/live-moderation/live-model';
import { AiModelPicker } from '../ai-connection/AiModelPicker';
import { aiErrorMessageKey } from '../ai-connection/ai-messages';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { PriceField } from '../PriceField';
import { useSettingsDraft } from '../../save/use-settings-draft';

interface LiveModelFormProps {
  provider: AiProvider;
  connection: AiConnectionInfo;
  disabled: boolean;
}

function LiveModelForm({ provider, connection, disabled }: LiveModelFormProps) {
  const { t } = useTranslation();
  const save = useSaveAiConnection();
  const draft = useSettingsDraft({
    snapshot: connection,
    fallback: EMPTY_LIVE_MODEL,
    valueOf: liveModelDraft,
    isValid: (value) => liveModelSave(provider.id, value) !== null,
    save: async (value) => {
      const request = liveModelSave(provider.id, value);
      if (request === null) return null;
      return savedConnectionFor((await save.mutateAsync(request)).connections, provider.id);
    },
    describeRejection: (error) => t(aiErrorMessageKey(error, 'settings.ai.saveFailed')),
  });
  const { model, inputPrice, outputPrice } = draft.value;

  return (
    <div className="max-w-md space-y-5">
      <AiModelPicker
        label={t('settings.live.escalation.model')}
        clearable
        draft={draftOf(provider, connection, { model })}
        disabled={disabled}
        onChange={(chosen) => {
          draft.update((current) => ({ ...current, model: chosen }));
        }}
      />
      <PriceField
        label={t('settings.live.escalation.inputPrice')}
        value={inputPrice}
        max={MAX_TOKEN_PRICE}
        invalid={parsedTokenPrice(inputPrice) === undefined}
        disabled={disabled}
        onChange={(price) => {
          draft.update((current) => ({ ...current, inputPrice: price }));
        }}
      />
      <PriceField
        label={t('settings.live.escalation.outputPrice')}
        value={outputPrice}
        max={MAX_TOKEN_PRICE}
        invalid={parsedTokenPrice(outputPrice) === undefined}
        disabled={disabled}
        onChange={(price) => {
          draft.update((current) => ({ ...current, outputPrice: price }));
        }}
      />
    </div>
  );
}

export function LiveModelSettings({ disabled }: { disabled: boolean }) {
  const load = useAiSettings(true);
  if (load.data === undefined) return <SettingsLoadPlaceholder loads={[load]} />;
  const { providers, connections, activeProvider } = load.data;
  const provider = providers.find((candidate) => candidate.id === activeProvider);
  const connection = activeProvider === null ? null : savedConnectionFor(connections, activeProvider);
  if (provider === undefined || connection === null) return null;
  return <LiveModelForm key={provider.id} provider={provider} connection={connection} disabled={disabled} />;
}
