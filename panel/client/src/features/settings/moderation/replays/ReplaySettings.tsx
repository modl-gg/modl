import { useTranslation } from 'react-i18next';
import { Check, Minus } from 'lucide-react';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import {
  useReplayServerStatuses,
  useReplaySettings,
  useSaveReplaySettings,
  type ReplayServerStatus,
  type ReplaySettings as ReplaySettingsValue,
  type VersionedReplaySettings,
} from '@/features/settings/moderation/replays/replay-settings';
import { describeError } from '@/api/http-error';
import { formatList } from '@/lib/list-format';
import { ANTICHEAT_NAME_MAX_LENGTH, REPLAY_SETTING_RANGES, type ReplayNumberSetting } from '@/features/settings/moderation/replays/replay-setting-bounds';
import { wholeNumberInRange } from '@/lib/whole-number';
import { ReplayRetentionSection, useReplayRetentionDraft } from '../../system/ReplayRetentionSection';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { NumberField, SwitchRow } from '../../layout/SettingFields';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { SettingsTable } from '../../layout/SettingsTable';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';
import { useSettingsDraft } from '../../save/use-settings-draft';

type NumberDrafts = Record<ReplayNumberSetting, string>;

interface ReplaySettingsDraft {
  enabled: boolean;
  recordEveryPlayer: boolean;
  recordOnAnticheatFlag: boolean;
  anticheatIntegration: boolean;
  anticheatName: string;
  numbers: NumberDrafts;
}

const NUMBER_SETTINGS: readonly ReplayNumberSetting[] = ['windowSeconds', 'radiusBlocks', 'memoryBudgetMb'];

const NUMBER_LABELS: Record<ReplayNumberSetting, { readonly label: string; readonly unit: string }> = {
  windowSeconds: { label: 'settings.replays.window', unit: 'settings.replays.seconds' },
  radiusBlocks: { label: 'settings.replays.radius', unit: 'settings.replays.blocks' },
  memoryBudgetMb: { label: 'settings.replays.memoryBudget', unit: 'settings.replays.megabytes' },
};

const FALLBACK_DRAFT: ReplaySettingsDraft = {
  enabled: false,
  recordEveryPlayer: true,
  recordOnAnticheatFlag: true,
  anticheatIntegration: false,
  anticheatName: '',
  numbers: { windowSeconds: '', radiusBlocks: '', memoryBudgetMb: '' },
};

function draftOf({ value }: VersionedReplaySettings): ReplaySettingsDraft {
  return {
    enabled: value.enabled,
    recordEveryPlayer: value.recordEveryPlayer,
    recordOnAnticheatFlag: value.recordOnAnticheatFlag,
    anticheatIntegration: value.anticheatIntegration,
    anticheatName: value.anticheatName,
    numbers: {
      windowSeconds: String(value.windowSeconds),
      radiusBlocks: String(value.radiusBlocks),
      memoryBudgetMb: String(value.memoryBudgetMb),
    },
  };
}

function numberOf(draft: ReplaySettingsDraft, setting: ReplayNumberSetting): number | null {
  return wholeNumberInRange(draft.numbers[setting], REPLAY_SETTING_RANGES[setting]);
}

function validAnticheatName(name: string): boolean {
  const trimmed = name.trim();
  return trimmed !== '' && trimmed.length <= ANTICHEAT_NAME_MAX_LENGTH;
}

function isValidDraft(draft: ReplaySettingsDraft): boolean {
  const numbersValid = !draft.enabled || NUMBER_SETTINGS.every((setting) => numberOf(draft, setting) !== null);
  return numbersValid && (!draft.anticheatIntegration || validAnticheatName(draft.anticheatName));
}

function visibleNumber(draft: ReplaySettingsDraft, base: ReplaySettingsValue, setting: ReplayNumberSetting): number | null {
  return draft.enabled ? numberOf(draft, setting) : base[setting];
}

function settingsOf(draft: ReplaySettingsDraft, base: ReplaySettingsValue): ReplaySettingsValue | null {
  if (!isValidDraft(draft)) return null;
  const windowSeconds = visibleNumber(draft, base, 'windowSeconds');
  const radiusBlocks = visibleNumber(draft, base, 'radiusBlocks');
  const memoryBudgetMb = visibleNumber(draft, base, 'memoryBudgetMb');
  if (windowSeconds === null || radiusBlocks === null || memoryBudgetMb === null) return null;
  return {
    enabled: draft.enabled,
    recordEveryPlayer: draft.recordEveryPlayer,
    recordOnAnticheatFlag: draft.recordOnAnticheatFlag,
    anticheatIntegration: draft.anticheatIntegration,
    anticheatName: draft.anticheatIntegration ? draft.anticheatName.trim() : base.anticheatName,
    windowSeconds,
    radiusBlocks,
    memoryBudgetMb,
  };
}

function StateMark({ active }: { active: boolean }) {
  const { t } = useTranslation();
  const Icon = active ? Check : Minus;
  return (
    <>
      <Icon className={active ? 'size-4 shrink-0 text-success' : 'size-4 shrink-0 text-muted-foreground/60'} aria-hidden="true" />
      <span className="sr-only">{t(active ? 'settings.replays.stateOn' : 'settings.replays.stateOff')}</span>
    </>
  );
}

function LoweredBudget({ budgetMb }: { budgetMb: number }) {
  const { t, i18n } = useTranslation();
  const value = new Intl.NumberFormat(i18n.language, { style: 'unit', unit: 'megabyte' }).format(budgetMb);
  return (
    <span className="tabular-nums text-warning">
      <span className="sr-only">{`${t('settings.replays.memoryBudget')} `}</span>
      {value}
    </span>
  );
}

function ServerStatusRow({ server, configuredBudgetMb }: { server: ReplayServerStatus; configuredBudgetMb: number }) {
  const { t, i18n } = useTranslation();
  const budgetMb = server.memoryBudgetMb;
  const lowered = server.replaysSupported && budgetMb !== null && budgetMb < configuredBudgetMb;
  return (
    <tr>
      <th scope="row" className="py-2 pr-3 text-left font-medium wrap-anywhere">{server.name || t('settings.servers.unnamed')}</th>
      <td className="py-2 pr-3">
        {server.replaysSupported && (
          <div className="flex flex-wrap items-center gap-x-2">
            <StateMark active={server.replaysActive} />
            {lowered && <LoweredBudget budgetMb={budgetMb} />}
          </div>
        )}
      </td>
      <td className="py-2">
        <div className="flex flex-wrap items-center gap-x-2">
          <StateMark active={server.anticheatIntegrationActive} />
          {server.detectedAnticheats.length > 0 && (
            <span className="min-w-0 text-muted-foreground wrap-anywhere">{formatList(server.detectedAnticheats, i18n.language)}</span>
          )}
        </div>
      </td>
    </tr>
  );
}

function ReplayRetention() {
  const { t } = useTranslation();
  const retention = useReplayRetentionDraft();
  const ownerOnly = useOwnerOnlyHint();
  const { query } = retention;
  if (!isSettingsLoadReady([query])) {
    return (
      <SettingsSection title={t('settings.replays.retention')}>
        <SettingsLoadPlaceholder loads={[query]} failureMessage={t('settings.dataRetention.loadFailed')} />
      </SettingsSection>
    );
  }
  return <ReplayRetentionSection title={t('settings.replays.retention')} hint={ownerOnly} retention={retention} />;
}

function ServerStatuses({ configuredBudgetMb }: { configuredBudgetMb: number }) {
  const { t } = useTranslation();
  const { statuses } = useReplayServerStatuses();
  if (statuses.length === 0) return null;
  return (
    <SettingsSection>
      <SettingsTable
        head={(
          <>
            <th scope="col">{t('settings.replays.servers')}</th>
            <th scope="col">{t('settings.replays.serverReplays')}</th>
            <th scope="col">{t('settings.replays.serverAnticheat')}</th>
          </>
        )}
      >
        {statuses.map((server) => <ServerStatusRow key={server.key} server={server} configuredBudgetMb={configuredBudgetMb} />)}
      </SettingsTable>
    </SettingsSection>
  );
}

const ReplaySettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const settings = useReplaySettings();
  const save = useSaveReplaySettings();
  const draft = useSettingsDraft({
    snapshot: settings.data,
    fallback: FALLBACK_DRAFT,
    valueOf: draftOf,
    isValid: isValidDraft,
    save: async (value, base) => {
      const next = settingsOf(value, base.value);
      if (next === null) return null;
      return save.mutateAsync({ expectedVersion: base.version, value: next });
    },
  });

  if (settings.data === undefined) {
    return <SettingsLoadPlaceholder loads={[settings]} failureMessage={describeError(settings.error, t('settings.replays.loadFailed'))} />;
  }

  const value = draft.value;
  const disabled = !canModify;
  const change = (patch: Partial<ReplaySettingsDraft>) => {
    draft.update((current) => ({ ...current, ...patch }));
  };
  const changeNumber = (setting: ReplayNumberSetting, text: string) => {
    draft.update((current) => ({ ...current, numbers: { ...current.numbers, [setting]: text } }));
  };
  const nameInvalid = !validAnticheatName(value.anticheatName);
  const numberField = (setting: ReplayNumberSetting) => (
    <NumberField
      layout="row"
      label={t(NUMBER_LABELS[setting].label)}
      unit={t(NUMBER_LABELS[setting].unit)}
      range={REPLAY_SETTING_RANGES[setting]}
      value={value.numbers[setting]}
      disabled={disabled}
      onChange={(text) => { changeNumber(setting, text); }}
    />
  );

  return (
    <SettingsSections>
      <SettingsSection title={t('settings.replays.recording')}>
        <SwitchRow
          id="replays-enabled"
          label={t('settings.replays.enabled')}
          checked={value.enabled}
          disabled={disabled}
          onChange={(enabled) => { change({ enabled }); }}
        />
        {value.enabled && (
          <>
            <SwitchRow
              id="replays-record-every-player"
              label={t('settings.replays.recordEveryPlayer')}
              checked={value.recordEveryPlayer}
              disabled={disabled}
              onChange={(recordEveryPlayer) => { change({ recordEveryPlayer }); }}
            />
            {numberField('windowSeconds')}
            <AdvancedSettings>
              {numberField('radiusBlocks')}
              {numberField('memoryBudgetMb')}
            </AdvancedSettings>
          </>
        )}
      </SettingsSection>

      <SettingsSection title={t('settings.replays.anticheat')}>
        <SwitchRow
          id="replays-anticheat-integration"
          label={t('settings.replays.anticheatIntegration')}
          checked={value.anticheatIntegration}
          disabled={disabled}
          onChange={(anticheatIntegration) => { change({ anticheatIntegration }); }}
        />
        {value.enabled && value.anticheatIntegration && (
          <SwitchRow
            id="replays-record-on-flag"
            label={t('settings.replays.recordOnAnticheatFlag')}
            checked={value.recordOnAnticheatFlag}
            disabled={disabled}
            onChange={(recordOnAnticheatFlag) => { change({ recordOnAnticheatFlag }); }}
          />
        )}
        {value.anticheatIntegration && (
          <Field label={t('settings.replays.anticheatName')} error={nameInvalid ? t('settings.replays.anticheatNameInvalid', { max: ANTICHEAT_NAME_MAX_LENGTH }) : null}>
            {(control) => (
              <Input
                {...control}
                value={value.anticheatName}
                maxLength={ANTICHEAT_NAME_MAX_LENGTH}
                disabled={disabled}
                className={FIELD_WIDTH.short}
                onChange={(event) => { change({ anticheatName: event.target.value }); }}
              />
            )}
          </Field>
        )}
      </SettingsSection>

      <ReplayRetention />

      <ServerStatuses configuredBudgetMb={settings.data.value.memoryBudgetMb} />
    </SettingsSections>
  );
};

export default ReplaySettings;
