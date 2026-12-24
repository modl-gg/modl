import { useTranslation } from 'react-i18next';
import { Notice } from '@/components/ui/notice';
import {
  LIVE_ALERT_KINDS,
  type LiveAlertKindId,
  type LiveEscalationValue,
  type LiveOutcomeDefaultsValue,
  type LiveOutcomeModeId,
  type LiveOutcomeStatsValue,
  type LiveOutcomesValue,
  type LiveRaidValue,
  type LiveScreenValue,
  type LiveUsageLimitsValue,
} from '@/hooks/data/live-moderation';
import { SettingsSection } from '../layout/SettingsSections';
import { ScreeningConnectionSettings } from '../screening/ScreeningConnectionSettings';
import { LiveNumber, LiveSelect, LiveSwitch } from './LiveFields';
import { LIVE_RANGES, percentOf, scoreOf } from './live-draft';
import { LiveModelSettings } from './LiveModelSettings';
import type { LiveOutcomeTarget } from './LiveRulesEditor';

const OUTCOME_LABELS: Record<LiveOutcomeModeId, string> = {
  flag: 'settings.live.outcomes.flag',
  act: 'settings.live.outcomes.act',
};
const OUTCOME_CHOICES: readonly LiveOutcomeModeId[] = ['flag', 'act'];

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

const LIMIT_FIELDS: readonly { key: keyof LiveUsageLimitsValue; label: string; unit?: string; range: { min: number; max: number } }[] = [
  { key: 'callsPerHour', label: 'settings.live.escalation.callsPerHour', range: LIVE_RANGES.callsPerHour },
  { key: 'callsPerDay', label: 'settings.live.escalation.callsPerDay', range: LIVE_RANGES.callsPerDay },
  { key: 'tokensPerDay', label: 'settings.live.escalation.tokensPerDay', range: LIVE_RANGES.tokensPerDay },
  { key: 'concurrentCalls', label: 'settings.live.escalation.concurrentCalls', range: LIVE_RANGES.concurrentCalls },
  { key: 'playerCooldownSeconds', label: 'settings.live.escalation.playerCooldown', unit: 'settings.live.seconds', range: LIVE_RANGES.playerCooldownSeconds },
];

interface LiveScreenSectionProps {
  screen: LiveScreenValue;
  acknowledgementMissing: boolean;
  connectionEditable: boolean;
  disabled: boolean;
  onChange: (screen: LiveScreenValue) => void;
}

export function LiveScreenSection({ screen, acknowledgementMissing, connectionEditable, disabled, onChange }: LiveScreenSectionProps) {
  const { t } = useTranslation();
  const categoryLabel = (category: string) => {
    const key = CATEGORY_LABELS[category];
    return key === undefined ? category : t(key);
  };
  return (
    <SettingsSection title={t('settings.live.screen.title')}>
      {acknowledgementMissing && <Notice variant="warning">{t('settings.live.screen.acknowledgementMissing')}</Notice>}
      {connectionEditable && <ScreeningConnectionSettings />}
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
    </SettingsSection>
  );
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
  return (
    <SettingsSection title={t('settings.live.escalation.title')}>
      {modelEditable && <LiveModelSettings disabled={disabled} />}
      <LiveSwitch id="live-escalation-enabled" label={t('settings.live.escalation.enabled')} checked={escalation.enabled}
        disabled={disabled || (!modelReady && !escalation.enabled)}
        onChange={(enabled) => { onChange({ ...escalation, enabled }); }} />
      {escalation.enabled && (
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
      )}
    </SettingsSection>
  );
}

interface OutcomeRowProps {
  target: LiveOutcomeTarget;
  outcomes: LiveOutcomesValue;
  stats: LiveOutcomeStatsValue | undefined;
  defaultMuteMinutes: number;
  disabled: boolean;
  onChange: (outcomes: LiveOutcomesValue) => void;
}

function OutcomeRow({ target, outcomes, stats, defaultMuteMinutes, disabled, onChange }: OutcomeRowProps) {
  const { t } = useTranslation();
  const rule = outcomes.rules.find((candidate) => candidate.outcomeTarget === target.id);
  const others = outcomes.rules.filter((candidate) => candidate.outcomeTarget !== target.id);
  const choice: LiveOutcomeModeId = rule?.mode ?? 'flag';
  const actAllowed = rule?.mode === 'act' || stats?.ready === true;
  const choose = (next: LiveOutcomeModeId) => {
    onChange({ ...outcomes, rules: [...others, { outcomeTarget: target.id, mode: next, maxMinutes: rule?.maxMinutes ?? defaultMuteMinutes }] });
  };
  return (
    <li className="flex flex-wrap items-end gap-4 py-4">
      <LiveSelect
        label={target.name}
        value={choice}
        choices={OUTCOME_CHOICES.map((option) => ({ value: option, label: t(OUTCOME_LABELS[option]), unavailable: option === 'act' && !actAllowed }))}
        disabled={disabled}
        onChange={choose}
      />
      {rule?.mode === 'act' && (
        <LiveNumber label={t('settings.live.outcomes.muteMinutes')} unit={t('settings.live.minutes')} value={rule.maxMinutes ?? Number.NaN}
          range={LIVE_RANGES.muteMinutes} disabled={disabled}
          onChange={(maxMinutes) => { onChange({ ...outcomes, rules: [...others, { ...rule, maxMinutes }] }); }} />
      )}
      {stats !== undefined && stats.decided > 0 && (
        <p className="pb-2 text-xs tabular-nums text-muted-foreground">
          {t('settings.live.outcomes.agreement', { agreed: stats.agreed, decided: stats.decided })}
        </p>
      )}
      {stats !== undefined && stats.pendingFlags > 0 && (
        <p className="pb-2 text-xs tabular-nums text-muted-foreground">
          {t('settings.live.outcomes.notTicketed', { count: stats.pendingFlags })}
        </p>
      )}
    </li>
  );
}

interface LiveOutcomeTableProps {
  outcomes: LiveOutcomesValue;
  targets: readonly LiveOutcomeTarget[];
  stats: readonly LiveOutcomeStatsValue[];
  classifiesSeparately: boolean;
  defaults: LiveOutcomeDefaultsValue;
  disabled: boolean;
  onChange: (outcomes: LiveOutcomesValue) => void;
}

export function LiveOutcomeTable({ outcomes, targets, stats, classifiesSeparately, defaults, disabled, onChange }: LiveOutcomeTableProps) {
  const { t } = useTranslation();
  const ticketsWithoutEscalation = outcomes.ticketWithoutEscalation;
  return (
    <SettingsSection title={t('settings.live.outcomes.title')}>
      {targets.length > 0 && (
        <ul className="divide-y">
          {targets.map((target) => (
            <OutcomeRow key={target.id} target={target} outcomes={outcomes} stats={stats.find((entry) => entry.outcomeTarget === target.id)}
              defaultMuteMinutes={defaults.muteMinutes} disabled={disabled} onChange={onChange} />
          ))}
        </ul>
      )}
      {LIVE_ALERT_KINDS.map((kind) => (
        <LiveSwitch key={kind} id={`live-alert-${kind}`} label={t(ALERT_LABELS[kind])} checked={outcomes.alerts[kind]} disabled={disabled}
          onChange={(enabled) => { onChange({ ...outcomes, alerts: { ...outcomes.alerts, [kind]: enabled } }); }} />
      ))}
      <LiveNumber label={t('settings.live.outcomes.ticketsPerDay')} value={outcomes.automodTicketsPerDay} range={LIVE_RANGES.automodTicketsPerDay}
        disabled={disabled} onChange={(automodTicketsPerDay) => { onChange({ ...outcomes, automodTicketsPerDay }); }} />
      {classifiesSeparately && (
        <LiveSwitch id="live-ticket-without-escalation" label={t('settings.live.outcomes.ticketWithoutEscalation')}
          checked={ticketsWithoutEscalation !== null} disabled={disabled}
          onChange={(enabled) => { onChange({ ...outcomes, ticketWithoutEscalation: enabled ? defaults.ticketWithoutEscalation : null }); }} />
      )}
      {classifiesSeparately && ticketsWithoutEscalation !== null && (
        <LiveNumber label={t('settings.live.outcomes.ticketScore')} unit={t('settings.live.percent')} value={percentOf(ticketsWithoutEscalation)}
          range={LIVE_RANGES.thresholdPercent} disabled={disabled}
          onChange={(percent) => { onChange({ ...outcomes, ticketWithoutEscalation: scoreOf(percent) }); }} />
      )}
      <LiveSwitch id="live-automod-webhook" label={t('settings.live.outcomes.webhook')} checked={outcomes.automodWebhook} disabled={disabled}
        onChange={(automodWebhook) => { onChange({ ...outcomes, automodWebhook }); }} />
    </SettingsSection>
  );
}

interface LiveRaidSectionProps {
  raid: LiveRaidValue;
  disabled: boolean;
  onChange: (raid: LiveRaidValue) => void;
}

export function LiveRaidSection({ raid, disabled, onChange }: LiveRaidSectionProps) {
  const { t } = useTranslation();
  const seconds = t('settings.live.seconds');
  return (
    <SettingsSection title={t('settings.live.raid.title')}>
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
