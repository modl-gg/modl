import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Notice } from '@/components/ui/notice';
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { usePermissions } from '@/hooks/use-permissions';
import {
  VOICE_CONTEXT_CHOICES,
  evidenceAcknowledged,
  useSaveVoiceChatSettings,
  useVoiceChatSettings,
  type VersionedVoiceChatSettings,
  type VoiceContextChoice,
  type VoiceChatValue,
} from '@/hooks/data/voice-chat-settings';
import { describeError } from '@/lib/http-error';
import { PRIVACY_CONTACT_MAX_LENGTH, VOICE_SETTING_RANGES, type VoiceNumberSetting } from '@/lib/voice-setting-bounds';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';
import { useSettingsPageCanModify } from './layout/SettingsPageFrame';
import { FIELD_WIDTH, SettingsLoading, SettingsSection, SettingsSections } from './layout/SettingsSections';
import { useSettingsDraft } from './save/use-settings-draft';

type NumberDrafts = Record<VoiceNumberSetting, string>;

interface VoiceChatDraft {
  enforceVoiceMutes: boolean;
  evidenceEnabled: boolean;
  bufferEveryone: boolean;
  contextSpeakers: VoiceContextChoice;
  privacyContact: string;
  numbers: NumberDrafts;
  acknowledgeEvidence: boolean;
}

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

function draftOf({ value }: VersionedVoiceChatSettings): VoiceChatDraft {
  return {
    enforceVoiceMutes: value.policy.enforceVoiceMutes,
    evidenceEnabled: value.flow.evidenceEnabled,
    bufferEveryone: value.flow.bufferEveryone,
    contextSpeakers: value.flow.contextSpeakers,
    privacyContact: value.flow.privacyContact,
    numbers: {
      windowSeconds: String(value.flow.windowSeconds),
      maxContextSpeakers: String(value.flow.maxContextSpeakers),
      memoryShareMb: String(value.policy.memoryShareMb),
      clipSeconds: String(value.policy.clipSeconds),
    },
    acknowledgeEvidence: false,
  };
}

function rangesOf(numbers: NumberDrafts): Readonly<Record<VoiceNumberSetting, WholeNumberRange>> {
  const windowSeconds = wholeNumberInRange(numbers.windowSeconds, VOICE_SETTING_RANGES.windowSeconds);
  const clip = VOICE_SETTING_RANGES.clipSeconds;
  return {
    ...VOICE_SETTING_RANGES,
    clipSeconds: windowSeconds === null ? clip : { min: clip.min, max: Math.min(clip.max, windowSeconds) },
  };
}

function parsedNumbers(numbers: NumberDrafts): Record<VoiceNumberSetting, number> | null {
  const ranges = rangesOf(numbers);
  const windowSeconds = wholeNumberInRange(numbers.windowSeconds, ranges.windowSeconds);
  const maxContextSpeakers = wholeNumberInRange(numbers.maxContextSpeakers, ranges.maxContextSpeakers);
  const memoryShareMb = wholeNumberInRange(numbers.memoryShareMb, ranges.memoryShareMb);
  const clipSeconds = wholeNumberInRange(numbers.clipSeconds, ranges.clipSeconds);
  if (windowSeconds === null || maxContextSpeakers === null || memoryShareMb === null || clipSeconds === null) return null;
  return { windowSeconds, maxContextSpeakers, memoryShareMb, clipSeconds };
}

function valueOf(draft: VoiceChatDraft): VoiceChatValue | null {
  const numbers = parsedNumbers(draft.numbers);
  if (numbers === null || draft.privacyContact.trim().length > PRIVACY_CONTACT_MAX_LENGTH) return null;
  return {
    policy: { enforceVoiceMutes: draft.enforceVoiceMutes, memoryShareMb: numbers.memoryShareMb, clipSeconds: numbers.clipSeconds },
    flow: {
      evidenceEnabled: draft.evidenceEnabled,
      bufferEveryone: draft.bufferEveryone,
      windowSeconds: numbers.windowSeconds,
      contextSpeakers: draft.contextSpeakers,
      maxContextSpeakers: numbers.maxContextSpeakers,
      privacyContact: draft.privacyContact.trim(),
    },
  };
}

interface NumberFieldProps {
  readonly definition: NumberFieldDefinition;
  readonly range: WholeNumberRange;
  readonly value: string;
  readonly disabled: boolean;
  readonly onChange: (value: string) => void;
}

function NumberField({ definition, range, value, disabled, onChange }: NumberFieldProps) {
  const { t } = useTranslation();
  const invalid = wholeNumberInRange(value, range) === null;
  return (
    <Field label={t(definition.labelKey)} error={invalid ? t('settings.replays.outOfRange', { min: range.min, max: range.max }) : null}>
      {(control) => (
        <div className="flex items-center gap-2">
          <Input
            {...control}
            type="number"
            inputMode="numeric"
            min={range.min}
            max={range.max}
            step={1}
            value={value}
            disabled={disabled}
            className={FIELD_WIDTH.number}
            onChange={(event) => { onChange(event.target.value); }}
          />
          <span className="text-sm text-muted-foreground">{t(definition.unitKey)}</span>
        </div>
      )}
    </Field>
  );
}

interface SwitchRowProps {
  readonly id: string;
  readonly label: string;
  readonly checked: boolean;
  readonly disabled: boolean;
  readonly onChange: (checked: boolean) => void;
}

function SwitchRow({ id, label, checked, disabled, onChange }: SwitchRowProps) {
  return (
    <div className="flex items-center justify-between gap-4">
      <Label htmlFor={id}>{label}</Label>
      <Switch id={id} checked={checked} disabled={disabled} onCheckedChange={onChange} />
    </div>
  );
}

const VoiceChatSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { isSuperAdmin } = usePermissions();
  const settings = useVoiceChatSettings();
  const save = useSaveVoiceChatSettings();
  const snapshot = settings.data ?? undefined;
  const acknowledged = snapshot !== undefined && evidenceAcknowledged(snapshot);
  const draft = useSettingsDraft({
    snapshot,
    fallback: FALLBACK_DRAFT,
    valueOf: draftOf,
    isValid: (candidate) => valueOf(candidate) !== null && (!candidate.evidenceEnabled || acknowledged || candidate.acknowledgeEvidence),
    save: async (candidate, base) => {
      const value = valueOf(candidate);
      if (value === null) return null;
      return save.mutateAsync({
        expectedVersion: base.version,
        value: { value, base, acknowledgeEvidence: candidate.acknowledgeEvidence && !acknowledged },
      });
    },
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

  const value = draft.value;
  const flowEditable = canModify && isSuperAdmin;
  const changeNumber = (setting: VoiceNumberSetting, text: string) => {
    draft.update((current) => ({ ...current, numbers: { ...current.numbers, [setting]: text } }));
  };
  const contactTooLong = value.privacyContact.trim().length > PRIVACY_CONTACT_MAX_LENGTH;
  const ranges = rangesOf(value.numbers);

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
              checked={value.bufferEveryone}
              disabled={!flowEditable}
              onChange={(bufferEveryone) => { draft.update((current) => ({ ...current, bufferEveryone })); }}
            />
            <NumberField definition={EVIDENCE_WINDOW} range={ranges.windowSeconds} value={value.numbers.windowSeconds} disabled={!flowEditable}
              onChange={(text) => { changeNumber('windowSeconds', text); }} />
            {POLICY_NUMBERS.map((definition) => (
              <NumberField key={definition.setting} definition={definition} range={ranges[definition.setting]} value={value.numbers[definition.setting]} disabled={!canModify}
                onChange={(text) => { changeNumber(definition.setting, text); }} />
            ))}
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
            {value.contextSpeakers === 'targetAndConversation' && (
              <NumberField definition={CONTEXT_LIMIT} range={ranges.maxContextSpeakers} value={value.numbers.maxContextSpeakers} disabled={!flowEditable}
                onChange={(text) => { changeNumber('maxContextSpeakers', text); }} />
            )}
          </>
        )}
      </SettingsSection>

      <SettingsSection title={t('voice.privacy.title')}>
        <Field label={t('voice.privacy.contact')} error={contactTooLong ? t('voice.privacy.contactTooLong', { max: PRIVACY_CONTACT_MAX_LENGTH }) : null}>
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
