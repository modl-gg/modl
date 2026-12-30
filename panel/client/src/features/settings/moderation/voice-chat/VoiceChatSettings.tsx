import { useTranslation } from 'react-i18next';
import { Checkbox } from '@/components/ui/Checkbox';
import { Field } from '@/components/ui/Field';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import { RadioGroup, RadioGroupItem } from '@/components/ui/RadioGroup';
import { Textarea } from '@/components/ui/Textarea';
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
import { PRIVACY_CONTACT_MAX_LENGTH, type VoiceNumberSetting } from '@/features/settings/moderation/voice-chat/voice-setting-bounds';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { NumberField, SwitchRow } from '../../layout/SettingFields';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { draftOf, isPrivacyContactTooLong, rangesOf, valueOf, type VoiceChatDraft } from './voice-chat-draft';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';

interface NumberFieldDefinition {
  readonly setting: VoiceNumberSetting;
  readonly labelKey: string;
  readonly unitKey: string;
}

const POLICY_NUMBERS: readonly NumberFieldDefinition[] = [
  { setting: 'memoryShareMb', labelKey: 'voice.evidence.memoryShare', unitKey: 'settings.replays.megabytes' },
  { setting: 'clipSeconds', labelKey: 'voice.evidence.clipSeconds', unitKey: 'settings.replays.seconds' },
];

const EVIDENCE_WINDOW: NumberFieldDefinition = { setting: 'windowSeconds', labelKey: 'voice.evidence.window', unitKey: 'settings.replays.seconds' };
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
  privacyContact: '',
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
  const contactTooLong = isPrivacyContactTooLong(value.privacyContact);
  const ranges = rangesOf(value.numbers);
  const numberField = ({ setting, labelKey, unitKey }: NumberFieldDefinition, editable: boolean, hint?: string) => (
    <NumberField
      key={setting}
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
            {numberField(EVIDENCE_WINDOW, flowEditable, ownerOnly)}
            {POLICY_NUMBERS.map((definition) => numberField(definition, canModify))}
            <RadioGroup
              value={value.contextSpeakers}
              disabled={!flowEditable}
              aria-label={t('voice.evidence.context.title')}
              onValueChange={(choice) => {
                const picked = VOICE_CONTEXT_CHOICES.find((candidate) => candidate === choice);
                if (picked !== undefined) draft.update((current) => ({ ...current, contextSpeakers: picked }));
              }}
            >
              {VOICE_CONTEXT_CHOICES.map((choice) => (
                <div key={choice} className="flex items-center gap-2">
                  <RadioGroupItem id={`voice-context-${choice}`} value={choice} />
                  <Label htmlFor={`voice-context-${choice}`}>{t(CONTEXT_LABEL_KEYS[choice])}</Label>
                </div>
              ))}
            </RadioGroup>
            {ownerOnly !== undefined && <p className="text-xs text-muted-foreground">{ownerOnly}</p>}
            {value.contextSpeakers === 'targetAndConversation' && numberField(CONTEXT_LIMIT, flowEditable)}
          </>
        )}
      </SettingsSection>

      <SettingsSection title={t('voice.privacy.title')}>
        <Field label={t('voice.privacy.contact')} hint={ownerOnly} error={contactTooLong ? t('voice.privacy.contactTooLong', { max: PRIVACY_CONTACT_MAX_LENGTH }) : null}>
          {(control) => (
            <Textarea
              {...control}
              rows={3}
              value={value.privacyContact}
              disabled={!flowEditable}
              onChange={(event) => { draft.update((current) => ({ ...current, privacyContact: event.target.value })); }}
            />
          )}
        </Field>
      </SettingsSection>
    </SettingsSections>
  );
};

export default VoiceChatSettings;
