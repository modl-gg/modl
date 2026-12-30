import { useTranslation } from 'react-i18next';
import {
  LIVE_ALERT_KINDS,
  type LiveAlertKindId,
  type LiveEscalationValue,
  type LiveOutcomeDefaultsValue,
  type LiveOutcomeStatsValue,
  type LiveOutcomesValue,
  type LiveRaidValue,
  type LiveScreenValue,
  type LiveUsageLimitsValue,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import type { WholeNumberRange } from '@/lib/whole-number';
import { SwitchRow } from '../../layout/SettingFields';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { SettingsSection } from '../../layout/SettingsSections';
import { SetupLink } from '../../layout/SetupLink';
import { useAiStatus } from '../ai-connection/ai';
import { ScreeningConnectionSettings, ScreeningLimits } from './screening/ScreeningConnectionSettings';
import { LiveNumber } from './LiveFields';
import { OutcomeTable } from './LiveTables';
import { LIVE_RANGES, percentOf, scoreOf } from './live-draft';
import { LiveModelSettings } from './LiveModelSettings';
import type { LiveOutcomeTarget } from './live-rule-choices';

const CATEGORY_LABELS: Readonly<Record<string, string>> = {
  harassment: 'settings.live.screen.categories.harassment',
  'harassment/threatening': 'settings.live.screen.categories.harassmentThreatening',
  hate: 'settings.live.screen.categories.hate',
  'hate/threatening': 'settings.live.screen.categories.hateThreatening',
  illicit: 'settings.live.screen.categories.illicit',
  'illicit/violent': 'settings.live.screen.categories.illicitViolent',
  'self-harm': 'settings.live.screen.categories.selfHarm',
  'self-harm/intent': 'settings.live.screen.categories.selfHarmIntent',
  'self-harm/instructions': 'settings.live.screen.categories.selfHarmInstructions',
  sexual: 'settings.live.screen.categories.sexual',
  'sexual/minors': 'settings.live.screen.categories.sexualMinors',
  violence: 'settings.live.screen.categories.violence',
  'violence/graphic': 'settings.live.screen.categories.violenceGraphic',
};

const ALERT_LABELS: Record<LiveAlertKindId, string> = {
  selfHarm: 'settings.live.outcomes.alertSelfHarm',
  threats: 'settings.live.outcomes.alertThreats',
};

const LIMIT_FIELDS: readonly { key: keyof LiveUsageLimitsValue; label: string; unit?: string; range: WholeNumberRange }[] = [
  { key: 'callsPerHour', label: 'settings.live.escalation.callsPerHour', range: LIVE_RANGES.callsPerHour },
  { key: 'callsPerDay', label: 'settings.live.escalation.callsPerDay', range: LIVE_RANGES.callsPerDay },
  { key: 'tokensPerDay', label: 'settings.live.escalation.tokensPerDay', range: LIVE_RANGES.tokensPerDay },
  { key: 'concurrentCalls', label: 'settings.live.escalation.concurrentCalls', range: LIVE_RANGES.concurrentCalls },
  { key: 'playerCooldownSeconds', label: 'settings.live.escalation.playerCooldown', unit: 'settings.live.seconds', range: LIVE_RANGES.playerCooldownSeconds },
];

interface LiveScreenSectionProps {
  screen: LiveScreenValue;
  connectionEditable: boolean;
  disabled: boolean;
  onChange: (screen: LiveScreenValue) => void;
}

export function LiveScreenSection({ screen, connectionEditable, disabled, onChange }: LiveScreenSectionProps) {
  const { t } = useTranslation();
  const categoryLabel = (category: string) => {
    const key = CATEGORY_LABELS[category];
    return key === undefined ? category : t(key);
  };
  return (
    <SettingsSection title={t('settings.live.screen.title')}>
      {connectionEditable && <ScreeningConnectionSettings />}
      <AdvancedSettings>
        <LiveNumber label={t('settings.live.screen.window')} unit={t('settings.live.seconds')} value={screen.windowSeconds}
          range={LIVE_RANGES.screenWindowSeconds} disabled={disabled} onChange={(windowSeconds) => { onChange({ ...screen, windowSeconds }); }} />
        {screen.thresholds.map((threshold, index) => (
          <LiveNumber
            key={threshold.category}
            label={categoryLabel(threshold.category)}
            unit={t('settings.live.percent')}
            value={percentOf(threshold.score)}
            range={LIVE_RANGES.thresholdPercent}
            disabled={disabled}
            onChange={(percent) => {
              onChange({ ...screen, thresholds: screen.thresholds.map((current, at) => (at === index ? { ...current, score: scoreOf(percent) } : current)) });
            }}
          />
        ))}
        {connectionEditable && <ScreeningLimits />}
      </AdvancedSettings>
    </SettingsSection>
  );
}

function EscalationNeeds() {
  const { t } = useTranslation();
  const status = useAiStatus(true);
  if (status.data === undefined) return null;
  return status.data.readiness === 'ready'
    ? t('settings.needs.liveModel')
    : <SetupLink page="ai-moderation">{t('settings.needs.aiProvider')}</SetupLink>;
}

interface LiveEscalationSectionProps {
  escalation: LiveEscalationValue;
  modelReady: boolean;
  modelEditable: boolean;
  disabled: boolean;
  onChange: (escalation: LiveEscalationValue) => void;
}

export function LiveEscalationSection({ escalation, modelReady, modelEditable, disabled, onChange }: LiveEscalationSectionProps) {
  const { t } = useTranslation();
  const limits = escalation.enabled && (
    <>
      {LIMIT_FIELDS.map((field) => (
        <LiveNumber
          key={field.key}
          label={t(field.label)}
          unit={field.unit === undefined ? undefined : t(field.unit)}
          value={escalation.limits[field.key]}
          range={field.range}
          disabled={disabled}
          onChange={(value) => { onChange({ ...escalation, limits: { ...escalation.limits, [field.key]: value } }); }}
        />
      ))}
      <LiveNumber label={t('settings.live.escalation.contextLines')} value={escalation.contextLines} range={LIVE_RANGES.contextLines}
        disabled={disabled} onChange={(contextLines) => { onChange({ ...escalation, contextLines }); }} />
      <LiveNumber label={t('settings.live.escalation.contextSeconds')} unit={t('settings.live.seconds')} value={escalation.contextSeconds}
        range={LIVE_RANGES.contextSeconds} disabled={disabled} onChange={(contextSeconds) => { onChange({ ...escalation, contextSeconds }); }} />
    </>
  );
  return (
    <SettingsSection title={t('settings.live.escalation.title')}>
      <SwitchRow id="live-escalation-enabled" label={t('settings.live.escalation.enabled')} checked={escalation.enabled}
        hint={modelReady ? undefined : <EscalationNeeds />}
        disabled={disabled || (!modelReady && !escalation.enabled)}
        onChange={(enabled) => { onChange({ ...escalation, enabled }); }} />
      {modelEditable
        ? <LiveModelSettings disabled={disabled} limits={limits} />
        : limits !== false && <AdvancedSettings>{limits}</AdvancedSettings>}
    </SettingsSection>
  );
}

interface LiveActionsProps {
  outcomes: LiveOutcomesValue;
  raid: LiveRaidValue | null;
  targets: readonly LiveOutcomeTarget[];
  stats: readonly LiveOutcomeStatsValue[];
  classifiesSeparately: boolean;
  defaults: LiveOutcomeDefaultsValue;
  disabled: boolean;
  onOutcomesChange: (outcomes: LiveOutcomesValue) => void;
  onRaidChange: (raid: LiveRaidValue) => void;
}

export function LiveActions({
  outcomes, raid, targets, stats, classifiesSeparately, defaults, disabled, onOutcomesChange, onRaidChange,
}: LiveActionsProps) {
  const { t } = useTranslation();
  const ticketsWithoutEscalation = outcomes.ticketWithoutEscalation;
  return (
    <div className="space-y-9">
      <OutcomeTable outcomes={outcomes} targets={targets} stats={stats} defaults={defaults} disabled={disabled} onChange={onOutcomesChange} />
      <div className="space-y-5">
        {LIVE_ALERT_KINDS.map((kind) => (
          <SwitchRow key={kind} id={`live-alert-${kind}`} label={t(ALERT_LABELS[kind])} checked={outcomes.alerts[kind]} disabled={disabled}
            onChange={(enabled) => { onOutcomesChange({ ...outcomes, alerts: { ...outcomes.alerts, [kind]: enabled } }); }} />
        ))}
        <SwitchRow id="live-automod-webhook" label={t('settings.live.outcomes.webhook')} checked={outcomes.automodWebhook} disabled={disabled}
          onChange={(automodWebhook) => { onOutcomesChange({ ...outcomes, automodWebhook }); }} />
        {classifiesSeparately && (
          <SwitchRow id="live-ticket-without-escalation" label={t('settings.live.outcomes.ticketWithoutEscalation')}
            checked={ticketsWithoutEscalation !== null} disabled={disabled}
            onChange={(enabled) => { onOutcomesChange({ ...outcomes, ticketWithoutEscalation: enabled ? defaults.ticketWithoutEscalation : null }); }} />
        )}
      </div>
      <AdvancedSettings>
        {classifiesSeparately && ticketsWithoutEscalation !== null && (
          <LiveNumber label={t('settings.live.outcomes.ticketScore')} unit={t('settings.live.percent')} value={percentOf(ticketsWithoutEscalation)}
            range={LIVE_RANGES.thresholdPercent} disabled={disabled}
            onChange={(percent) => { onOutcomesChange({ ...outcomes, ticketWithoutEscalation: scoreOf(percent) }); }} />
        )}
        <LiveNumber label={t('settings.live.outcomes.ticketsPerDay')} value={outcomes.automodTicketsPerDay} range={LIVE_RANGES.automodTicketsPerDay}
          disabled={disabled} onChange={(automodTicketsPerDay) => { onOutcomesChange({ ...outcomes, automodTicketsPerDay }); }} />
        {raid !== null && <RaidSettings raid={raid} disabled={disabled} onChange={onRaidChange} />}
      </AdvancedSettings>
    </div>
  );
}

interface RaidSettingsProps {
  raid: LiveRaidValue;
  disabled: boolean;
  onChange: (raid: LiveRaidValue) => void;
}

function RaidSettings({ raid, disabled, onChange }: RaidSettingsProps) {
  const { t } = useTranslation();
  const seconds = t('settings.live.seconds');
  return (
    <SettingsSection title={t('settings.live.raid.title')} className="space-y-3 pt-4">
      <LiveNumber label={t('settings.live.raid.flaggedShare')} unit={t('settings.live.percent')} value={raid.flaggedSharePercent}
        range={LIVE_RANGES.flaggedSharePercent} disabled={disabled} onChange={(flaggedSharePercent) => { onChange({ ...raid, flaggedSharePercent }); }} />
      <LiveNumber label={t('settings.live.raid.flaggedFloor')} value={raid.flaggedFloorPlayers} range={LIVE_RANGES.flaggedFloorPlayers}
        disabled={disabled} onChange={(flaggedFloorPlayers) => { onChange({ ...raid, flaggedFloorPlayers }); }} />
      <LiveNumber label={t('settings.live.raid.flaggedWindow')} unit={seconds} value={raid.flaggedWindowSeconds} range={LIVE_RANGES.flaggedWindowSeconds}
        disabled={disabled} onChange={(flaggedWindowSeconds) => { onChange({ ...raid, flaggedWindowSeconds }); }} />
      <LiveNumber label={t('settings.live.raid.repeatPlayers')} value={raid.repeatPlayers} range={LIVE_RANGES.repeatPlayers}
        disabled={disabled} onChange={(repeatPlayers) => { onChange({ ...raid, repeatPlayers }); }} />
      <LiveNumber label={t('settings.live.raid.repeatCharacters')} value={raid.repeatMinCharacters} range={LIVE_RANGES.repeatMinCharacters}
        disabled={disabled} onChange={(repeatMinCharacters) => { onChange({ ...raid, repeatMinCharacters }); }} />
      <LiveNumber label={t('settings.live.raid.repeatWindow')} unit={seconds} value={raid.repeatWindowSeconds} range={LIVE_RANGES.repeatWindowSeconds}
        disabled={disabled} onChange={(repeatWindowSeconds) => { onChange({ ...raid, repeatWindowSeconds }); }} />
    </SettingsSection>
  );
}
