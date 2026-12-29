import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PUNISHMENT_CATEGORY_LABEL_KEYS } from '@/features/punishment/punishment-category-labels';
import {
  SEVERITIES,
  UNSET_OFFENSE_DURATIONS,
  UNSET_SEVERITY_DURATIONS,
  offersVoiceScope,
  requiredDurations,
  type DurationSetting,
  type OffenseLevel,
  type Severity,
} from '@/features/punishment/punishment-durations';
import { PUNISHMENT_TYPE_LIMITS } from '@/features/settings/limits';
import { PUNISHMENT_TYPE_NAME_MAX_LENGTH, allHaveEnforceableLength, isValidPunishmentTypeName } from '@/features/settings/moderation/punishment-types/punishment-type-limits';
import {
  DEFAULT_VOICE_SCOPE,
  VOICE_SCOPE_CHOICES,
  VOICE_SCOPE_LABEL_KEYS,
  isVoiceScopeChoice,
  type VoiceScopeChoice,
} from '@/features/punishment/voice-scope';
import { Button } from '@/components/ui/Button';
import { Checkbox } from '@/components/ui/Checkbox';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { Textarea } from '@/components/ui/Textarea';
import type { CustomPunishmentCategory, PunishmentTypeConfig, PunishmentTypeUpdate, SeverityPoints } from '@/features/settings/moderation/punishment-types/punishment-types';
import AppealFormEditor, { EMPTY_APPEAL_FORM } from './AppealFormEditor';
import { DEFAULT_SINGLE_SEVERITY_DURATIONS, DEFAULT_SINGLE_SEVERITY_POINTS } from './new-punishment-type';
import { OffenseDurationsEditor, PointsInput } from './PunishmentDurationsEditor';

type PermanentTrigger = 'username' | 'skin';

const UNSET_POINTS: SeverityPoints = { low: 0, regular: 0, severe: 0 };

const SEVERITY_LABEL_KEYS: Record<Severity, string> = {
  low: 'settings.page.lowSeverity',
  regular: 'settings.page.regularSeverity',
  severe: 'settings.page.severeSeverity',
};

const SEVERITY_VALUE_PLACEHOLDERS: Record<Severity, string> = { low: '24', regular: '48', severe: '72' };

function voiceScopeInEffect(type: PunishmentTypeConfig): VoiceScopeChoice | null {
  return offersVoiceScope(type) ? type.voiceScope ?? DEFAULT_VOICE_SCOPE : null;
}

function withVoiceScopeInEffect(type: PunishmentTypeConfig): PunishmentTypeConfig {
  return { ...type, voiceScope: voiceScopeInEffect(type) };
}

interface VoiceScopeSelectProps {
  value: VoiceScopeChoice;
  onChange: (scope: VoiceScopeChoice) => void;
}

function VoiceScopeSelect({ value, onChange }: VoiceScopeSelectProps) {
  const { t } = useTranslation();
  return (
    <div className="space-y-2">
      <Label htmlFor="edit-punishment-voice-scope">{t('voice.scope.label')}</Label>
      <Select
        value={value}
        onValueChange={(scope) => {
          if (isVoiceScopeChoice(scope)) onChange(scope);
        }}
      >
        <SelectTrigger id="edit-punishment-voice-scope" className="max-w-xs">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          {VOICE_SCOPE_CHOICES.map((choice) => (
            <SelectItem key={choice} value={choice}>{t(VOICE_SCOPE_LABEL_KEYS[choice])}</SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}

function isCustomCategory(value: string): value is CustomPunishmentCategory {
  return value === 'Gameplay' || value === 'Social';
}

function permanentChange(trigger: PermanentTrigger, checked: boolean): Partial<PunishmentTypeConfig> {
  if (!checked) {
    return trigger === 'username' ? { permanentUntilUsernameChange: false } : { permanentUntilSkinChange: false };
  }
  return {
    permanentUntilUsernameChange: trigger === 'username',
    permanentUntilSkinChange: trigger === 'skin',
    singleSeverityPunishment: false,
    canBeAltBlocking: false,
    canBeStatWiping: false,
  };
}

function singleSeverityChange(type: PunishmentTypeConfig, checked: boolean): Partial<PunishmentTypeConfig> {
  if (!checked) return { singleSeverityPunishment: false };
  const currentPoints = type.singleSeverityPoints ?? 0;
  return {
    singleSeverityPunishment: true,
    singleSeverityDurations: type.singleSeverityDurations ?? DEFAULT_SINGLE_SEVERITY_DURATIONS,
    singleSeverityPoints: currentPoints === 0 ? DEFAULT_SINGLE_SEVERITY_POINTS : currentPoints,
  };
}

interface OptionCheckboxProps {
  id: string;
  label: string;
  checked: boolean;
  disabled?: boolean;
  onChange: (checked: boolean) => void;
}

function OptionCheckbox({ id, label, checked, disabled = false, onChange }: OptionCheckboxProps) {
  return (
    <div className="flex items-center gap-2">
      <Checkbox
        id={id}
        checked={checked}
        disabled={disabled}
        onCheckedChange={(state) => {
          onChange(state === true);
        }}
      />
      <Label htmlFor={id} className="font-normal">{label}</Label>
    </div>
  );
}

interface PunishmentTypeDialogProps {
  punishment: PunishmentTypeConfig;
  onClose: () => void;
  onSave: (update: PunishmentTypeUpdate) => void;
  isSaving: boolean;
}

export default function PunishmentTypeDialog({ punishment, onClose, onSave, isSaving }: PunishmentTypeDialogProps) {
  const { t } = useTranslation();
  const [draft, setDraft] = useState(punishment);

  const change = (patch: Partial<PunishmentTypeConfig>) => {
    setDraft((current) => ({ ...current, ...patch }));
  };

  const changeSingleSeverityDuration = (level: OffenseLevel, setting: DurationSetting) => {
    setDraft((current) => ({
      ...current,
      singleSeverityDurations: { ...(current.singleSeverityDurations ?? UNSET_OFFENSE_DURATIONS), [level]: setting },
    }));
  };

  const changeSeverityDuration = (severity: Severity, level: OffenseLevel, setting: DurationSetting) => {
    setDraft((current) => {
      const durations = current.durations ?? UNSET_SEVERITY_DURATIONS;
      return { ...current, durations: { ...durations, [severity]: { ...durations[severity], [level]: setting } } };
    });
  };

  const changePoints = (severity: Severity, value: number) => {
    setDraft((current) => ({ ...current, points: { ...(current.points ?? UNSET_POINTS), [severity]: value } }));
  };

  const permanentUntilChange = draft.permanentUntilUsernameChange || draft.permanentUntilSkinChange;
  const voiceScope = voiceScopeInEffect(draft);
  const usesSeverityScale = !draft.singleSeverityPunishment && !permanentUntilChange;
  const nameAccepted = !draft.isCustomizable || isValidPunishmentTypeName(draft.name);
  const durationsAccepted = !draft.isCustomizable || allHaveEnforceableLength(requiredDurations(draft));

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-w-4xl max-h-[90vh] overflow-hidden" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{punishment.name}</DialogTitle>
        </DialogHeader>

        <Tabs defaultValue="configuration" className="min-w-0">
          <TabsList className="grid w-full grid-cols-2">
            <TabsTrigger value="configuration">{t('settings.page.configuration')}</TabsTrigger>
            <TabsTrigger value="appeal-form">{t('settings.page.appealForm')}</TabsTrigger>
          </TabsList>

          <TabsContent value="configuration" className="mt-4 max-h-[60vh] space-y-6 overflow-y-auto px-1 pb-1">
            {draft.isCustomizable && (
              <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
                <div className="space-y-2">
                  <Label htmlFor="edit-punishment-name">{t('settings.page.punishmentName')}</Label>
                  <Input
                    id="edit-punishment-name"
                    value={draft.name}
                    maxLength={PUNISHMENT_TYPE_NAME_MAX_LENGTH}
                    onChange={(event) => {
                      change({ name: event.target.value });
                    }}
                  />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="edit-punishment-category">{t('settings.page.category')}</Label>
                  <Select
                    value={draft.category}
                    onValueChange={(category) => {
                      if (isCustomCategory(category)) change({ category });
                    }}
                  >
                    <SelectTrigger id="edit-punishment-category">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="Gameplay">{t(PUNISHMENT_CATEGORY_LABEL_KEYS.gameplay)}</SelectItem>
                      <SelectItem value="Social">{t(PUNISHMENT_CATEGORY_LABEL_KEYS.social)}</SelectItem>
                    </SelectContent>
                  </Select>
                </div>
              </div>
            )}

            <div className="space-y-2">
              <Label htmlFor="staff-description">{t('settings.page.staffDescription')}</Label>
              <Textarea
                id="staff-description"
                placeholder={t('settings.page.staffDescriptionPlaceholder')}
                value={draft.staffDescription}
                maxLength={PUNISHMENT_TYPE_LIMITS.staffDescriptionLength}
                onChange={(event) => {
                  change({ staffDescription: event.target.value });
                }}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="player-description">{t('settings.page.playerDescription')}</Label>
              <Textarea
                id="player-description"
                placeholder={t('settings.page.playerDescriptionPlaceholder')}
                value={draft.playerDescription}
                maxLength={PUNISHMENT_TYPE_LIMITS.playerDescriptionLength}
                onChange={(event) => {
                  change({ playerDescription: event.target.value });
                }}
              />
            </div>

            {voiceScope !== null && (
              <VoiceScopeSelect
                value={voiceScope}
                onChange={(scope) => {
                  change({ voiceScope: scope });
                }}
              />
            )}

            <section className="space-y-3">
              <h4 className="text-sm font-semibold">{t('settings.page.punishmentOptions')}</h4>
              <OptionCheckbox
                id="silentByDefault"
                label={t('settings.page.silentByDefault')}
                checked={draft.silentByDefault}
                onChange={(silentByDefault) => {
                  change({ silentByDefault });
                }}
              />
              {draft.isCustomizable && (
                <>
                  <OptionCheckbox
                    id="canBeAltBlocking"
                    label={t('settings.page.canBeAltBlocking')}
                    checked={draft.canBeAltBlocking}
                    disabled={permanentUntilChange}
                    onChange={(canBeAltBlocking) => {
                      change({ canBeAltBlocking });
                    }}
                  />
                  <OptionCheckbox
                    id="canBeStatWiping"
                    label={t('settings.page.canBeStatWiping')}
                    checked={draft.canBeStatWiping}
                    disabled={permanentUntilChange}
                    onChange={(canBeStatWiping) => {
                      change({ canBeStatWiping });
                    }}
                  />
                  <OptionCheckbox
                    id="permanentUntilUsernameChange"
                    label={t('settings.page.permanentUntilUsernameChange')}
                    checked={draft.permanentUntilUsernameChange}
                    onChange={(checked) => {
                      change(permanentChange('username', checked));
                    }}
                  />
                  <OptionCheckbox
                    id="permanentUntilSkinChange"
                    label={t('settings.page.permanentUntilSkinChange')}
                    checked={draft.permanentUntilSkinChange}
                    onChange={(checked) => {
                      change(permanentChange('skin', checked));
                    }}
                  />
                  <OptionCheckbox
                    id="singleSeverityPunishment"
                    label={t('settings.page.singleSeverityPunishment')}
                    checked={draft.singleSeverityPunishment}
                    disabled={permanentUntilChange}
                    onChange={(checked) => {
                      setDraft((current) => ({ ...current, ...singleSeverityChange(current, checked) }));
                    }}
                  />
                  {draft.singleSeverityPunishment && (
                    <div className="grid max-w-sm grid-cols-1 gap-3 pl-6">
                      <OffenseDurationsEditor
                        idPrefix={`single-${draft.ordinal}`}
                        durations={draft.singleSeverityDurations ?? UNSET_OFFENSE_DURATIONS}
                        valuePlaceholder={SEVERITY_VALUE_PLACEHOLDERS.low}
                        lockPermanentDurations={false}
                        onChange={changeSingleSeverityDuration}
                      />
                      <PointsInput
                        id={`single-points-${draft.ordinal}`}
                        value={draft.singleSeverityPoints}
                        onChange={(singleSeverityPoints) => {
                          change({ singleSeverityPoints });
                        }}
                      />
                    </div>
                  )}
                </>
              )}
            </section>

            {draft.isCustomizable && usesSeverityScale && (
              <section className="space-y-3">
                <h4 className="text-sm font-semibold">{t('settings.page.durations')}</h4>
                <div className="grid grid-cols-1 gap-6 md:grid-cols-3">
                  {SEVERITIES.map((severity) => (
                    <div key={severity} className="space-y-3">
                      <h5 className="text-sm font-medium">{t(SEVERITY_LABEL_KEYS[severity])}</h5>
                      <OffenseDurationsEditor
                        idPrefix={`${severity}-${draft.ordinal}`}
                        durations={(draft.durations ?? UNSET_SEVERITY_DURATIONS)[severity]}
                        valuePlaceholder={SEVERITY_VALUE_PLACEHOLDERS[severity]}
                        lockPermanentDurations
                        onChange={(level, setting) => {
                          changeSeverityDuration(severity, level, setting);
                        }}
                      />
                      <PointsInput
                        id={`${severity}-points-${draft.ordinal}`}
                        value={draft.points?.[severity]}
                        onChange={(value) => {
                          changePoints(severity, value);
                        }}
                      />
                    </div>
                  ))}
                </div>
              </section>
            )}
          </TabsContent>

          <TabsContent value="appeal-form" className="mt-4 max-h-[60vh] space-y-4 overflow-y-auto px-1 pb-1">
            <OptionCheckbox
              id="isAppealable"
              label={t('settings.page.isAppealable')}
              checked={draft.isAppealable}
              onChange={(isAppealable) => {
                change({ isAppealable });
              }}
            />
            <AppealFormEditor
              appealForm={draft.appealForm}
              appealable={draft.isAppealable}
              onChange={(update) => {
                setDraft((current) => ({ ...current, appealForm: update(current.appealForm ?? EMPTY_APPEAL_FORM) }));
              }}
            />
          </TabsContent>
        </Tabs>

        <DialogFooter className="gap-2">
          <Button variant="outline" onClick={onClose}>{t('common.cancel')}</Button>
          <Button
            disabled={isSaving || !nameAccepted || !durationsAccepted}
            onClick={() => {
              onSave({ opened: withVoiceScopeInEffect(punishment), edited: withVoiceScopeInEffect(draft) });
            }}
          >
            {t('common.save')}
          </Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
