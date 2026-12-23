import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Notice } from '@/components/ui/notice';
import { useAiModerationSettings } from '@/hooks/data/settings';
import {
  EMPTY_LIVE_MODERATION,
  NO_HEURISTIC_LIMITS,
  liveSaveFailure,
  useLiveModerationHealth,
  useLiveModerationSettings,
  useLiveModerationStats,
  useSaveLiveModeration,
  type LiveModerationValue,
  type LivePolicyValue,
  type VersionedLiveModeration,
} from '@/hooks/data/live-moderation';
import { PERMISSIONS, usePermissions } from '@/hooks/use-permissions';
import { describeError } from '@/lib/http-error';
import { useSettingsPageCanModify } from './layout/SettingsPageFrame';
import { SettingsLoading, SettingsSections } from './layout/SettingsSections';
import { LiveModeSection } from './live/LiveModeSection';
import { LiveEscalationSection, LiveOutcomeTable, LiveRaidSection, LiveScreenSection } from './live/LivePolicySections';
import { LiveRulesEditor, type LiveOutcomeTarget } from './live/LiveRulesEditor';
import { LiveHealthLines, LiveWatchSection } from './live/LiveStatusSections';
import { isValidLiveDraft, normalizedLiveValue } from './live/live-draft';
import { useSettingsDraft } from './save/use-settings-draft';

const SAVE_FAILURE_KEYS = {
  notReady: 'settings.live.errors.notReady',
  limitsInvalid: 'settings.live.errors.limitsInvalid',
  rulesInvalid: 'settings.live.errors.rulesInvalid',
} as const;

function useOutcomeTargets(): LiveOutcomeTarget[] {
  const aiModeration = useAiModerationSettings();
  const configs = aiModeration.data?.value.aiPunishmentConfigs ?? {};
  return Object.entries(configs)
    .map(([id, config]) => ({ id, name: config.name }))
    .sort((left, right) => left.name.localeCompare(right.name));
}

const LiveModerationSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { isSuperAdmin, hasPermission } = usePermissions();
  const settings = useLiveModerationSettings();
  const stats = useLiveModerationStats();
  const health = useLiveModerationHealth();
  const targets = useOutcomeTargets();
  const save = useSaveLiveModeration();
  const draft = useSettingsDraft<VersionedLiveModeration, LiveModerationValue>({
    snapshot: settings.data,
    fallback: EMPTY_LIVE_MODERATION,
    valueOf: (snapshot) => snapshot.value,
    isValid: (value) => isValidLiveDraft(value, settings.data?.heuristicLimits ?? NO_HEURISTIC_LIMITS),
    describeRejection: (error) => {
      const failure = liveSaveFailure(error);
      return failure === null ? null : t(SAVE_FAILURE_KEYS[failure]);
    },
    save: async (value, base) => save.mutateAsync({ expectedVersion: base.version, value: { base, value: normalizedLiveValue(value) } }),
  });

  if (settings.isPending) return <SettingsLoading />;
  if (settings.isError) {
    return (
      <div className="space-y-3">
        <Notice variant="error" announce>{describeError(settings.error, t('settings.live.loadFailed'))}</Notice>
        <Button type="button" variant="outline" size="sm" onClick={() => { void settings.refetch(); }}>{t('common.retry')}</Button>
      </div>
    );
  }

  const value = draft.value;
  const disabled = !canModify;
  const dataFlowDisabled = disabled || !isSuperAdmin;
  const changePolicy = (patch: Partial<LivePolicyValue>) => {
    draft.update((current) => ({ ...current, policy: { ...current.policy, ...patch } }));
  };
  const changeDataFlow = (dataFlow: LiveModerationValue['dataFlow']) => {
    draft.update((current) => ({ ...current, dataFlow }));
  };
  const chatActive = value.dataFlow.chatMode !== 'off';

  return (
    <SettingsSections>
      <LiveModeSection dataFlow={value.dataFlow} disabled={dataFlowDisabled} chatLoggingAvailable={health.data?.chatLoggingAvailable ?? true}
        onChange={changeDataFlow} />
      <LiveHealthLines chatMode={value.dataFlow.chatMode} />
      {chatActive && (
        <>
          <LiveRulesEditor rules={value.policy.rules} limits={settings.data.heuristicLimits} targets={targets} disabled={disabled}
            onChange={(rules) => { changePolicy({ rules }); }} />
          <LiveScreenSection screen={value.policy.screen} connectionEditable={isSuperAdmin} disabled={disabled}
            onChange={(screen) => { changePolicy({ screen }); }} />
          <LiveEscalationSection escalation={value.policy.escalation} modelReady={settings.data.escalationReady} disabled={disabled}
            onChange={(escalation) => { changePolicy({ escalation }); }} />
          <LiveOutcomeTable outcomes={value.policy.outcomes} targets={targets} stats={stats.data ?? []}
            classifiesSeparately={settings.data.screeningKind === 'moderationApi'} defaults={settings.data.outcomeDefaults} disabled={disabled}
            onChange={(outcomes) => { changePolicy({ outcomes }); }} />
          <LiveRaidSection raid={value.policy.raid} disabled={disabled} onChange={(raid) => { changePolicy({ raid }); }} />
        </>
      )}
      {hasPermission(PERMISSIONS.VOICE_WATCH) && <LiveWatchSection />}
    </SettingsSections>
  );
};

export default LiveModerationSettings;
