import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useAiSettings, useSaveAiConnection, type AiConnectionInfo, type AiProvider } from '@/features/settings/moderation/ai-connection/ai';
import { draftOf, savedConnectionFor } from '@/features/settings/moderation/ai-connection/ai-connection';
import { EMPTY_LIVE_MODEL, MAX_TOKEN_PRICE, liveModelDraft, liveModelSave, parsedTokenPrice } from '@/features/settings/moderation/live-moderation/live-model';
import { AiModelPicker } from '../ai-connection/AiModelPicker';
import { aiErrorMessageKey } from '../ai-connection/ai-messages';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { PriceField } from '../PriceField';
import { useSettingsDraft } from '../../save/use-settings-draft';

interface LiveModelFormProps {
  provider: AiProvider;
  connection: AiConnectionInfo;
  disabled: boolean;
  limits: ReactNode;
}

function LiveModelForm({ provider, connection, disabled, limits }: LiveModelFormProps) {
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
    <>
      <div className="max-w-md">
        <AiModelPicker
          label={t('settings.live.escalation.model')}
          clearable
          draft={draftOf(provider, connection, { model })}
          disabled={disabled}
          onChange={(chosen) => {
            draft.update((current) => ({ ...current, model: chosen }));
          }}
        />
      </div>
      <AdvancedSettings>
        <PriceField
          layout="row"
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
          layout="row"
          label={t('settings.live.escalation.outputPrice')}
          value={outputPrice}
          max={MAX_TOKEN_PRICE}
          invalid={parsedTokenPrice(outputPrice) === undefined}
          disabled={disabled}
          onChange={(price) => {
            draft.update((current) => ({ ...current, outputPrice: price }));
          }}
        />
        {limits}
      </AdvancedSettings>
    </>
  );
}

export function LiveModelSettings({ disabled, limits }: Pick<LiveModelFormProps, 'disabled' | 'limits'>) {
  const load = useAiSettings(true);
  const limitsAlone = limits !== false && <AdvancedSettings>{limits}</AdvancedSettings>;
  if (load.data === undefined) return <><SettingsLoadPlaceholder loads={[load]} />{limitsAlone}</>;
  const { providers, connections, activeProvider } = load.data;
  const provider = providers.find((candidate) => candidate.id === activeProvider);
  const connection = activeProvider === null ? null : savedConnectionFor(connections, activeProvider);
  if (provider === undefined || connection === null) return limitsAlone;
  return <LiveModelForm key={provider.id} provider={provider} connection={connection} disabled={disabled} limits={limits} />;
}
