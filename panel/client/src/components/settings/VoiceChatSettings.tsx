import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Notice } from '@/components/ui/notice';
import { Switch } from '@/components/ui/switch';
import {
  useSaveVoiceChatPolicy,
  useVoiceChatSettings,
  type VersionedVoiceChatPolicy,
  type VoiceChatPolicy,
} from '@/hooks/data/voice-chat-settings';
import { describeError } from '@/lib/http-error';
import { useSettingsPageCanModify } from './layout/SettingsPageFrame';
import { SettingsLoading, SettingsSection, SettingsSections } from './layout/SettingsSections';
import { useSettingsDraft } from './save/use-settings-draft';

const FALLBACK_POLICY: VoiceChatPolicy = { enforceVoiceMutes: true };

const policyOf = ({ value }: VersionedVoiceChatPolicy): VoiceChatPolicy => value;

const VoiceChatSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const settings = useVoiceChatSettings();
  const save = useSaveVoiceChatPolicy();
  const draft = useSettingsDraft({
    snapshot: settings.data ?? undefined,
    fallback: FALLBACK_POLICY,
    valueOf: policyOf,
    save: async (value, base) => save.mutateAsync({ expectedVersion: base.version, value }),
  });

  if (settings.isPending) return <SettingsLoading />;
  if (settings.isError || settings.data === null) {
    return (
      <div className="space-y-3">
        <Notice variant="error" announce>{describeError(settings.error, t('voice.loadFailed'))}</Notice>
        <Button type="button" variant="outline" size="sm" onClick={() => { void settings.refetch(); }}>{t('common.retry')}</Button>
      </div>
    );
  }

  return (
    <SettingsSections>
      <SettingsSection title={t('voice.mutes.title')}>
        <div className="flex items-center justify-between gap-4">
          <Label htmlFor="voice-mutes-enforce">{t('voice.mutes.enforce')}</Label>
          <Switch
            id="voice-mutes-enforce"
            checked={draft.value.enforceVoiceMutes}
            disabled={!canModify}
            onCheckedChange={(enforceVoiceMutes) => { draft.update({ enforceVoiceMutes }); }}
          />
        </div>
      </SettingsSection>
    </SettingsSections>
  );
};

export default VoiceChatSettings;
