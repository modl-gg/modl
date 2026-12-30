import { useTranslation } from 'react-i18next';
import { useAiModerationSettings } from '@/features/settings/tickets/ai-moderation/ai-moderation-settings';
import {
  EMPTY_LIVE_MODERATION,
  liveSaveFailure,
  useLiveModerationHealth,
  useLiveModerationSettings,
  useLiveModerationStats,
  useSaveLiveModeration,
  type LiveModerationValue,
  type LivePolicyValue,
  type VersionedLiveModeration,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { Notice } from '@/components/ui/Notice';
import { describeError } from '@/api/http-error';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import type { SettingsLoad } from '../../layout/settings-load';
import { SettingsLoadGate, SettingsLoadPlaceholder, SettingsSections } from '../../layout/SettingsSections';
import { SettingsTabs } from '../../layout/SettingsTabs';
import { LiveModeSection, LiveVoiceSection } from './LiveModeSection';
import { LiveActions, LiveEscalationSection, LiveScreenSection } from './LivePolicySections';
import { LiveRulesEditor } from './LiveRulesEditor';
import { LiveHealthLines, LiveWatchSection } from './LiveStatusSections';
import { isValidLiveDraft, liveDraftProblems, needsVoiceAcknowledgement, normalizedLiveValue, visibleLiveValue } from './live-draft';
import type { LiveOutcomeTarget } from './live-rule-choices';
import { liveRuleProblemText } from './live-rule-problem';
import { useSettingsDraft } from '../../save/use-settings-draft';

const SAVE_FAILURE_KEYS = {
  notReady: 'settings.live.errors.notReady',
  limitsInvalid: 'settings.live.errors.limitsInvalid',
  rulesInvalid: 'settings.live.errors.rulesInvalid',
  transcriptionMissing: 'settings.transcription.readiness.notConfigured',
  transcriptionNotLocal: 'settings.live.errors.transcriptionNotLocal',
  acknowledgementRequired: 'settings.transcription.error.acknowledgementRequired',
} as const;

function useOutcomeTargets(): { load: SettingsLoad; targets: LiveOutcomeTarget[] } {
  const load = useAiModerationSettings();
  const configs = load.data?.value.aiPunishmentConfigs ?? {};
  const targets = Object.entries(configs)
    .map(([id, config]) => ({ id, name: config.name }))
    .sort((left, right) => left.name.localeCompare(right.name));
  return { load, targets };
}

const LiveModerationSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { isSuperAdmin, hasPermission } = usePermissions();
  const settings = useLiveModerationSettings();
  const stats = useLiveModerationStats();
  const health = useLiveModerationHealth();
  const outcomeTargets = useOutcomeTargets();
  const save = useSaveLiveModeration();
  const acknowledgementNeeded = (value: LiveModerationValue) => needsVoiceAcknowledgement(
    value.dataFlow.voiceMode, settings.data?.voice.acknowledged ?? false, isSuperAdmin);
  const draft = useSettingsDraft<VersionedLiveModeration, LiveModerationValue>({
    snapshot: settings.data,
    fallback: EMPTY_LIVE_MODERATION,
    valueOf: (snapshot) => snapshot.value,
    isValid: (value) => settings.data !== undefined
      && isValidLiveDraft(visibleLiveValue(value, settings.data.value, settings.data.screeningKind), settings.data.heuristicLimits)
      && (!acknowledgementNeeded(value) || value.acknowledgeLiveTranscription),
    describeRejection: (error) => {
      const failure = liveSaveFailure(error);
      return liveRuleProblemText(error, t) ?? (failure === null ? null : t(SAVE_FAILURE_KEYS[failure]));
    },
    save: async (value, base) => save.mutateAsync({
      base,
      value: normalizedLiveValue(visibleLiveValue(value, base.value, base.screeningKind)),
    }),
  });

  if (settings.data === undefined) {
    return <SettingsLoadPlaceholder loads={[settings]} failureMessage={describeError(settings.error, t('settings.live.loadFailed'))} />;
  }

  const { load: targetsLoad, targets } = outcomeTargets;
  const value = draft.value;
  const disabled = !canModify;
  const dataFlowDisabled = disabled || !isSuperAdmin;
  const changePolicy = (patch: Partial<LivePolicyValue>) => {
    draft.update((current) => ({ ...current, policy: { ...current.policy, ...patch } }));
  };
  const changeDataFlow = (dataFlow: LiveModerationValue['dataFlow']) => {
    draft.update((current) => ({
      ...current,
      dataFlow,
      acknowledgeLiveTranscription: current.acknowledgeLiveTranscription && dataFlow.voiceMode !== 'off',
    }));
  };
  const acknowledgeVoice = (acknowledgeLiveTranscription: boolean) => {
    draft.update((current) => ({ ...current, acknowledgeLiveTranscription }));
  };
  const chatActive = value.dataFlow.chatMode !== 'off';
  const voiceActive = value.dataFlow.voiceMode !== 'off';
  const active = chatActive || voiceActive;
  const problems = liveDraftProblems(visibleLiveValue(value, settings.data.value, settings.data.screeningKind), settings.data.heuristicLimits);

  return (
    <div className="space-y-6">
      {active && settings.data.screeningAcknowledgementMissing && <Notice variant="warning">{t('settings.live.screen.acknowledgementMissing')}</Notice>}
      <SettingsTabs
        tabs={[
          {
            id: 'general',
            label: t('settings.groups.general'),
            invalid: draft.isDirty && acknowledgementNeeded(value) && !value.acknowledgeLiveTranscription,
            content: (
              <SettingsSections>
                <LiveModeSection dataFlow={value.dataFlow} disabled={dataFlowDisabled} chatLoggingAvailable={health.data?.chatLoggingAvailable ?? true}
                  transcriptionReady={settings.data.voice.transcriptionReady} acknowledgementNeeded={acknowledgementNeeded(value)}
                  acknowledged={value.acknowledgeLiveTranscription} onChange={changeDataFlow} onAcknowledge={acknowledgeVoice} />
                {voiceActive && (
                  <LiveVoiceSection voice={value.dataFlow.voice} transcriptionReady={settings.data.voice.transcriptionReady}
                    everyoneAllowed={settings.data.voice.everyoneAllowed} disabled={dataFlowDisabled}
                    onChange={(next) => { changeDataFlow({ ...value.dataFlow, voice: next }); }} />
                )}
                <LiveHealthLines chatMode={value.dataFlow.chatMode} voiceMode={value.dataFlow.voiceMode} />
                {hasPermission(PERMISSIONS.VOICE_WATCH) && <LiveWatchSection />}
              </SettingsSections>
            ),
          },
          {
            id: 'rules',
            label: t('settings.live.tabs.rules'),
            invalid: problems.rules,
            content: (
              <SettingsLoadGate loads={[targetsLoad]}>
                <LiveRulesEditor rules={value.policy.rules} limits={settings.data.heuristicLimits} targets={targets} disabled={disabled}
                  onChange={(update) => {
                    draft.update((current) => ({ ...current, policy: { ...current.policy, rules: update(current.policy.rules) } }));
                  }} />
              </SettingsLoadGate>
            ),
          },
          {
            id: 'ai',
            label: t('settings.live.tabs.ai'),
            invalid: problems.ai,
            content: (
              <SettingsSections>
                <LiveScreenSection screen={value.policy.screen} connectionEditable={isSuperAdmin} disabled={disabled}
                  onChange={(screen) => { changePolicy({ screen }); }} />
                <LiveEscalationSection escalation={value.policy.escalation} modelReady={settings.data.escalationReady}
                  modelEditable={isSuperAdmin} disabled={disabled}
                  onChange={(escalation) => { changePolicy({ escalation }); }} />
              </SettingsSections>
            ),
          },
          {
            id: 'actions',
            label: t('settings.live.tabs.actions'),
            invalid: problems.actions,
            content: (
              <SettingsLoadGate loads={[targetsLoad]}>
                <LiveActions outcomes={value.policy.outcomes} raid={chatActive ? value.policy.raid : null} targets={targets} stats={stats.data ?? []}
                  classifiesSeparately={settings.data.screeningKind === 'moderationApi'} defaults={settings.data.outcomeDefaults} disabled={disabled}
                  onOutcomesChange={(outcomes) => { changePolicy({ outcomes }); }}
                  onRaidChange={(raid) => { changePolicy({ raid }); }} />
              </SettingsLoadGate>
            ),
          },
        ]}
      />
    </div>
  );
};

export default LiveModerationSettings;
