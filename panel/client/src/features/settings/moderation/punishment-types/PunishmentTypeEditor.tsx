import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { Redirect } from 'wouter';
import { refusalText } from '@/api/refusal-messages';
import { usePermissions } from '@/app/session/use-permissions';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { TrashSolid } from '@/components/ui/solid-icons';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { Textarea } from '@/components/ui/Textarea';
import { isConfigurableInSettings, isCustomPunishmentOrdinal } from '@/features/punishment/manual-punishments';
import { requiredDurations, restrictsIdentity } from '@/features/punishment/punishment-durations';
import { VOICE_SCOPE_CHOICES, VOICE_SCOPE_LABEL_KEYS, isVoiceScopeChoice } from '@/features/punishment/voice-scope';
import { PUNISHMENT_TYPE_LIMITS } from '@/features/settings/limits';
import { settingsPagePath } from '@/features/settings/settings-access';
import type { SettingsItemProps } from '@/features/settings/settings-pages';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsPageAction, SettingsPageActionButton, SettingsPageFrame } from '../../layout/SettingsPageFrame';
import { FIELD_WIDTH, SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { SettingsSaveScope } from '../../save/SettingsSaveScope';
import { useSettingsDraft } from '../../save/use-settings-draft';
import AppealFormEditor, { EMPTY_APPEAL_FORM } from './AppealFormEditor';
import { PunishmentCategorySelect } from './PunishmentCategorySelect';
import { PunishmentLengthsTable } from './PunishmentLengthsTable';
import { LENGTH_MODES, lengthModeOf, withLengthMode, withRulesInEffect, withStartingLengths, type LengthMode } from './punishment-type-lengths';
import { PUNISHMENT_TYPE_NAME_MAX_LENGTH, allHaveEnforceableLength, isValidPunishmentTypeName } from './punishment-type-limits';
import { toPunishmentTypeConfig, usePunishmentTypeConfigs, useUpdatePunishmentType, type PunishmentTypeConfig } from './punishment-types';
import { usePunishmentTypeDeletion } from './use-punishment-type-deletion';

const LIST_PATH = settingsPagePath('punishment-types');

const LENGTH_MODE_LABEL_KEYS: Record<LengthMode, string> = {
  severity: 'settings.page.lengthBySeverity',
  offenses: 'settings.page.lengthByOffenses',
  nameChange: 'settings.page.permanentUntilUsernameChange',
  skinChange: 'settings.page.permanentUntilSkinChange',
};

interface TypeTabProps {
  type: PunishmentTypeConfig;
  onChange: (update: (type: PunishmentTypeConfig) => PunishmentTypeConfig) => void;
}

function GeneralTab({ type, onChange }: TypeTabProps) {
  const { t } = useTranslation();
  const id = useId();
  const change = (patch: Partial<PunishmentTypeConfig>) => { onChange((current) => ({ ...current, ...patch })); };
  const effective = withRulesInEffect(type);
  const permanentUntilChange = restrictsIdentity(type);

  return (
    <div className="space-y-6">
      {type.isCustomizable && (
        <div className="grid gap-x-4 gap-y-6 md:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor={`${id}-name`}>{t('settings.page.punishmentName')}</Label>
            <Input
              id={`${id}-name`}
              value={type.name}
              maxLength={PUNISHMENT_TYPE_NAME_MAX_LENGTH}
              aria-invalid={!isValidPunishmentTypeName(type.name)}
              onChange={(event) => { change({ name: event.target.value }); }}
            />
          </div>
          <div className="space-y-2">
            <Label htmlFor={`${id}-category`}>{t('settings.page.category')}</Label>
            <PunishmentCategorySelect id={`${id}-category`} value={type.category} onChange={(category) => { change({ category }); }} />
          </div>
        </div>
      )}
      <div className="space-y-2">
        <Label htmlFor={`${id}-staff`}>{t('settings.page.staffDescription')}</Label>
        <Textarea
          id={`${id}-staff`}
          placeholder={t('settings.page.staffDescriptionPlaceholder')}
          value={type.staffDescription}
          maxLength={PUNISHMENT_TYPE_LIMITS.staffDescriptionLength}
          onChange={(event) => { change({ staffDescription: event.target.value }); }}
        />
      </div>
      <div className="space-y-2">
        <Label htmlFor={`${id}-player`}>{t('settings.page.playerDescription')}</Label>
        <Textarea
          id={`${id}-player`}
          placeholder={t('settings.page.playerDescriptionPlaceholder')}
          value={type.playerDescription}
          maxLength={PUNISHMENT_TYPE_LIMITS.playerDescriptionLength}
          onChange={(event) => { change({ playerDescription: event.target.value }); }}
        />
      </div>
      {effective.voiceScope !== null && (
        <div className="space-y-2">
          <Label htmlFor={`${id}-voice-scope`}>{t('voice.scope.label')}</Label>
          <Select
            value={effective.voiceScope}
            onValueChange={(voiceScope) => {
              if (isVoiceScopeChoice(voiceScope)) change({ voiceScope });
            }}
          >
            <SelectTrigger id={`${id}-voice-scope`} className={FIELD_WIDTH.text}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {VOICE_SCOPE_CHOICES.map((choice) => (
                <SelectItem key={choice} value={choice}>{t(VOICE_SCOPE_LABEL_KEYS[choice])}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      )}
      <div className="divide-y border-t">
        <SwitchRow
          id={`${id}-silent`}
          label={t('settings.page.silentByDefault')}
          hint={t('settings.page.silentByDefaultHint')}
          checked={type.silentByDefault}
          onChange={(silentByDefault) => { change({ silentByDefault }); }}
        />
        {type.isCustomizable && (
          <>
            <SwitchRow
              id={`${id}-alt-blocking`}
              label={t('settings.page.canBeAltBlocking')}
              hint={t('settings.page.canBeAltBlockingHint')}
              checked={effective.canBeAltBlocking}
              disabled={permanentUntilChange}
              onChange={(canBeAltBlocking) => { change({ canBeAltBlocking }); }}
            />
            <SwitchRow
              id={`${id}-stat-wiping`}
              label={t('settings.page.canBeStatWiping')}
              hint={t('settings.page.canBeStatWipingHint')}
              checked={effective.canBeStatWiping}
              disabled={permanentUntilChange}
              onChange={(canBeStatWiping) => { change({ canBeStatWiping }); }}
            />
          </>
        )}
      </div>
    </div>
  );
}

interface LengthsTabProps extends TypeTabProps {
  saved: PunishmentTypeConfig;
}

function LengthsTab({ type, saved, onChange }: LengthsTabProps) {
  const { t } = useTranslation();
  const id = useId();

  return (
    <div className="space-y-8">
      <div className="space-y-2">
        <Label htmlFor={`${id}-mode`}>{t('settings.page.length')}</Label>
        <Select
          value={lengthModeOf(type)}
          onValueChange={(next) => {
            const mode = LENGTH_MODES.find((candidate) => candidate === next);
            if (mode !== undefined) onChange((current) => withLengthMode(current, mode));
          }}
        >
          <SelectTrigger id={`${id}-mode`} className={FIELD_WIDTH.text}>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {LENGTH_MODES.map((mode) => (
              <SelectItem key={mode} value={mode}>{t(LENGTH_MODE_LABEL_KEYS[mode])}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      {!restrictsIdentity(type) && (
        <PunishmentLengthsTable
          key={lengthModeOf(type)}
          type={withStartingLengths(type, saved)}
          onChange={(update) => { onChange((current) => update(withStartingLengths(current, saved))); }}
        />
      )}
    </div>
  );
}

function AppealTab({ type, onChange }: TypeTabProps) {
  const { t } = useTranslation();
  const switchId = useId();

  return (
    <div className="space-y-6">
      <SwitchRow
        id={switchId}
        label={t('settings.page.isAppealable')}
        checked={type.isAppealable}
        onChange={(isAppealable) => { onChange((current) => ({ ...current, isAppealable })); }}
      />
      {type.isAppealable && (
        <AppealFormEditor
          appealForm={type.appealForm}
          onChange={(update) => { onChange((current) => ({ ...current, appealForm: update(current.appealForm ?? EMPTY_APPEAL_FORM) })); }}
        />
      )}
    </div>
  );
}

function hasValidName(type: PunishmentTypeConfig): boolean {
  return !type.isCustomizable || isValidPunishmentTypeName(type.name);
}

function hasValidLengths(type: PunishmentTypeConfig, saved: PunishmentTypeConfig): boolean {
  return !type.isCustomizable || allHaveEnforceableLength(requiredDurations(withStartingLengths(type, saved)));
}

function invalidTabClass(valid: boolean): string | undefined {
  return valid ? undefined : 'text-destructive-text hover:text-destructive-text data-[state=active]:text-destructive-text';
}

function PunishmentTypeForm({ type }: { type: PunishmentTypeConfig }) {
  const { t } = useTranslation();
  const updateType = useUpdatePunishmentType();
  const deletion = usePunishmentTypeDeletion();
  const { value, update } = useSettingsDraft({
    snapshot: type,
    fallback: type,
    valueOf: (saved) => saved,
    save: async (edited, opened) => toPunishmentTypeConfig(
      await updateType.mutateAsync({ opened: withRulesInEffect(opened), edited: withRulesInEffect(withStartingLengths(edited, opened)) }),
      type.ordinal,
    ),
    isValid: (edited) => hasValidName(edited) && hasValidLengths(edited, type),
    describeRejection: (error) => refusalText(error, t, t('settings.page.updatePunishmentTypeFailed')),
  });

  return (
    <>
      {isCustomPunishmentOrdinal(type.ordinal) && (
        <SettingsPageAction>
          <SettingsPageActionButton
            icon={TrashSolid}
            label={t('settings.punishment.deletePunishmentType')}
            destructive
            disabled={deletion.isDeleting}
            onClick={() => { deletion.requestDeletion(type); }}
          />
        </SettingsPageAction>
      )}
      <Tabs defaultValue="general">
        <TabsList>
          <TabsTrigger value="general" className={invalidTabClass(hasValidName(value))}>{t('settings.groups.general')}</TabsTrigger>
          {type.isCustomizable && <TabsTrigger value="lengths" className={invalidTabClass(hasValidLengths(value, type))}>{t('settings.page.lengths')}</TabsTrigger>}
          <TabsTrigger value="appeal-form">{t('settings.page.appealForm')}</TabsTrigger>
        </TabsList>
        <TabsContent value="general" className="mt-7"><GeneralTab type={value} onChange={update} /></TabsContent>
        {type.isCustomizable && <TabsContent value="lengths" className="mt-7"><LengthsTab type={value} saved={type} onChange={update} /></TabsContent>}
        <TabsContent value="appeal-form" className="mt-4"><AppealTab type={value} onChange={update} /></TabsContent>
      </Tabs>
      {deletion.dialog}
    </>
  );
}

export default function PunishmentTypeEditor({ item, canModify }: SettingsItemProps) {
  const { canLoadSettingsData } = usePermissions();
  const types = usePunishmentTypeConfigs({ enabled: canLoadSettingsData('punishmentTypes') });

  if (!canModify) return <Redirect to={LIST_PATH} replace />;
  if (types.data === undefined || !isSettingsLoadReady([types])) return <SettingsLoadPlaceholder loads={[types]} />;

  const type = types.data.find((candidate) => String(candidate.ordinal) === item);
  if (type === undefined || !isConfigurableInSettings(type.ordinal)) return <Redirect to={LIST_PATH} replace />;

  return (
    <SettingsPageFrame title={type.name} back={LIST_PATH} canModify={canModify}>
      <SettingsSaveScope>
        <PunishmentTypeForm type={type} />
      </SettingsSaveScope>
    </SettingsPageFrame>
  );
}
