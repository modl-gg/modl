import { useTranslation } from 'react-i18next';
import { Checkbox } from '@/components/ui/Checkbox';
import { Field } from '@/components/ui/Field';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { usePermissions } from '@/app/session/use-permissions';
import {
  VOICE_CONTEXT_CHOICES,
  evidenceAcknowledged,
  useSaveVoiceChatSettings,
  useVoiceChatSettings,
  type VersionedVoiceChatSettings,
  type VoiceContextChoice,
} from '@/features/settings/moderation/voice-chat/voice-chat-settings';
import { describeError } from '@/api/http-error';
import type { VoiceNumberSetting } from '@/features/settings/moderation/voice-chat/voice-setting-bounds';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { NumberField, SwitchRow } from '../../layout/SettingFields';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { draftOf, rangesOf, valueOf, type VoiceChatDraft } from './voice-chat-draft';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';

interface NumberFieldDefinition {
  readonly setting: VoiceNumberSetting;
  readonly labelKey: string;
  readonly unitKey: string;
}

const BUFFER_WINDOW: NumberFieldDefinition = { setting: 'windowSeconds', labelKey: 'voice.evidence.window', unitKey: 'settings.replays.seconds' };
const CLIP_LENGTH: NumberFieldDefinition = { setting: 'clipSeconds', labelKey: 'voice.evidence.clipSeconds', unitKey: 'settings.replays.seconds' };
const MEMORY_BUDGET: NumberFieldDefinition = { setting: 'memoryShareMb', labelKey: 'voice.evidence.memoryShare', unitKey: 'settings.replays.megabytes' };
const CONTEXT_LIMIT: NumberFieldDefinition = { setting: 'maxContextSpeakers', labelKey: 'voice.evidence.maxContextSpeakers', unitKey: 'voice.evidence.speakers' };

const CONTEXT_LABEL_KEYS: Readonly<Record<VoiceContextChoice, string>> = {
  targetOnly: 'voice.evidence.context.targetOnly',
  targetAndConversation: 'voice.evidence.context.targetAndConversation',
};

const FALLBACK_DRAFT: VoiceChatDraft = {
  enforceVoiceMutes: true,
  evidenceEnabled: false,
  bufferEveryone: false,
  contextSpeakers: 'targetAndConversation',
  numbers: { windowSeconds: '', maxContextSpeakers: '', memoryShareMb: '', clipSeconds: '' },
  acknowledgeEvidence: false,
};

function draftOfSettings({ value }: VersionedVoiceChatSettings): VoiceChatDraft {
  return draftOf(value);
}

const VoiceChatSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { isSuperAdmin } = usePermissions();
  const settings = useVoiceChatSettings();
  const save = useSaveVoiceChatSettings();
  const snapshot = settings.data;
  const acknowledged = snapshot !== undefined && evidenceAcknowledged(snapshot);
  const flowEditable = canModify && isSuperAdmin;
  const ownerOnly = useOwnerOnlyHint();
  const draft = useSettingsDraft({
    snapshot,
    fallback: FALLBACK_DRAFT,
    valueOf: draftOfSettings,
    isValid: (candidate) => snapshot !== undefined && valueOf(candidate, snapshot.value) !== null
      && (!candidate.evidenceEnabled || acknowledged || candidate.acknowledgeEvidence || !flowEditable),
    save: async (candidate, base) => {
      const value = valueOf(candidate, base.value);
      if (value === null) return null;
      return save.mutateAsync({ value, base, acknowledgeEvidence: candidate.acknowledgeEvidence && !acknowledged });
    },
  });

  if (snapshot === undefined) {
    return <SettingsLoadPlaceholder loads={[settings]} failureMessage={describeError(settings.error, t('voice.loadFailed'))} />;
  }

  const value = draft.value;
  const changeNumber = (setting: VoiceNumberSetting, text: string) => {
    draft.update((current) => ({ ...current, numbers: { ...current.numbers, [setting]: text } }));
  };
  const ranges = rangesOf(value.numbers);
  const numberField = ({ setting, labelKey, unitKey }: NumberFieldDefinition, editable: boolean, hint?: string) => (
    <NumberField
      layout="row"
      label={t(labelKey)}
      unit={t(unitKey)}
      hint={hint}
      range={ranges[setting]}
      value={value.numbers[setting]}
      disabled={!editable}
      onChange={(text) => { changeNumber(setting, text); }}
    />
  );

  return (
    <SettingsSections>
      <SettingsSection title={t('voice.mutes.title')}>
        <SwitchRow
          id="voice-mutes-enforce"
          label={t('voice.mutes.enforce')}
          checked={value.enforceVoiceMutes}
          disabled={!canModify}
          onChange={(enforceVoiceMutes) => { draft.update((current) => ({ ...current, enforceVoiceMutes })); }}
        />
      </SettingsSection>

      <SettingsSection title={t('voice.evidence.title')}>
        <SwitchRow
          id="voice-evidence-enabled"
          label={t('voice.evidence.enabled')}
          hint={ownerOnly}
          checked={value.evidenceEnabled}
          disabled={!flowEditable}
          onChange={(evidenceEnabled) => { draft.update((current) => ({ ...current, evidenceEnabled })); }}
        />
        {value.evidenceEnabled && !acknowledged && (
          <Notice variant="warning">
            <div className="space-y-2">
              <p>{t('voice.evidence.warning')}</p>
              <div className="flex items-center gap-2">
                <Checkbox
                  id="voice-evidence-acknowledge"
                  checked={value.acknowledgeEvidence}
                  disabled={!flowEditable}
                  onCheckedChange={(checked) => { draft.update((current) => ({ ...current, acknowledgeEvidence: checked === true })); }}
                />
                <Label htmlFor="voice-evidence-acknowledge">{t('voice.evidence.acknowledge')}</Label>
              </div>
            </div>
          </Notice>
        )}
        {value.evidenceEnabled && (
          <>
            <SwitchRow
              id="voice-evidence-everyone"
              label={t('voice.evidence.bufferEveryone')}
              hint={ownerOnly}
              checked={value.bufferEveryone}
              disabled={!flowEditable}
              onChange={(bufferEveryone) => { draft.update((current) => ({ ...current, bufferEveryone })); }}
            />
            {numberField(BUFFER_WINDOW, flowEditable, ownerOnly)}
            {numberField(CLIP_LENGTH, canModify)}
            <Field label={t('voice.evidence.context.title')} hint={ownerOnly}>
              {(control) => (
                <Select
                  value={value.contextSpeakers}
                  disabled={!flowEditable}
                  onValueChange={(choice) => {
                    const picked = VOICE_CONTEXT_CHOICES.find((candidate) => candidate === choice);
                    if (picked !== undefined) draft.update((current) => ({ ...current, contextSpeakers: picked }));
                  }}
                >
                  <SelectTrigger {...control} className={FIELD_WIDTH.text}>
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {VOICE_CONTEXT_CHOICES.map((choice) => (
                      <SelectItem key={choice} value={choice}>{t(CONTEXT_LABEL_KEYS[choice])}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              )}
            </Field>
            <AdvancedSettings>
              {numberField(MEMORY_BUDGET, canModify)}
              {value.contextSpeakers === 'targetAndConversation' && numberField(CONTEXT_LIMIT, flowEditable, ownerOnly)}
            </AdvancedSettings>
          </>
        )}
      </SettingsSection>
    </SettingsSections>
  );
};

export default VoiceChatSettings;
