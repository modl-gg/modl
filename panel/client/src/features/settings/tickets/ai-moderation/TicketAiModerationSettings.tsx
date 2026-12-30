import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { Field } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Label } from '@/components/ui/Label';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { Checkbox } from '@/components/ui/Checkbox';
import { Notice } from '@/components/ui/Notice';
import { Switch } from '@/components/ui/Switch';
import { Textarea } from '@/components/ui/Textarea';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import type { PunishmentType } from '@proto/modl/v1/settings_pb.ts';
import {
  REPORT_TRANSCRIPTION_MODES,
  type AiModerationConfig,
  type AiVoiceReadiness,
  type ReportTranscriptionModeId,
} from '@/features/settings/tickets/ai-moderation/ai-moderation-settings';
import { usePermissions } from '@/app/session/use-permissions';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { AiWarnings } from './AiNotices';
import { AiProviderSettings } from './AiProviderSettings';
import { SwitchRow } from '../../layout/SettingFields';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { aiPunishmentConfigKey, canToggleAiReview, selectableAiPunishmentTypes } from '@/features/settings/tickets/ai-moderation/ai-moderation';
import { useAiStatus } from '@/features/settings/moderation/ai-connection/ai';
import { usePunishmentTypes } from '@/features/punishment/punishments';
import { SettingsLoadGate, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { SetupLink } from '../../layout/SetupLink';
import { SettingsEditorDialog } from '../../layout/SettingsEditorDialog';
import { SettingsTabLink, SettingsTabs } from '../../layout/SettingsTabs';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';
import { useAiModerationDraft } from './use-ai-moderation-state';

export interface AIPunishmentConfig {
  id: string;
  name: string;
  aiDescription: string;
  enabled: boolean;
}

const NO_PUNISHMENT_TYPES: PunishmentType[] = [];

const TicketAiModerationSettings = () => {
  const { t } = useTranslation();
  const { canLoadSettingsData, isSuperAdmin } = usePermissions();
  const canLoadPunishmentTypes = canLoadSettingsData('punishmentTypes');
  const punishmentTypesQuery = usePunishmentTypes({ enabled: canLoadPunishmentTypes });
  const punishmentTypes = punishmentTypesQuery.data ?? NO_PUNISHMENT_TYPES;
  const { draft, load, readiness, acknowledgementNeeded } = useAiModerationDraft();
  const { data: aiStatus } = useAiStatus(true);
  const [isAddDialogOpen, setIsAddDialogOpen] = useState(false);
  const [editedConfig, setEditedConfig] = useState<AIPunishmentConfig | null>(null);
  const confirmation = useConfirmation();
  const canModify = useSettingsPageCanModify();
  const aiModerationSettings = draft.value;
  const setAiModerationSettings = draft.update;
  const configs = Object.values(aiModerationSettings.aiPunishmentConfigs);
  const addableTypes = selectableAiPunishmentTypes(punishmentTypes, Object.keys(aiModerationSettings.aiPunishmentConfigs));

  const removeConfig = async (config: AIPunishmentConfig) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.tickets.removeAIPunishmentTitle'),
      description: t('settings.tickets.removeAIPunishmentConfirm', { name: config.name || t('common.unknown') }),
      action: t('common.remove'),
      destructive: true,
    });
    if (!confirmed) return;
    setAiModerationSettings((prev) => ({
      ...prev,
      aiPunishmentConfigs: Object.fromEntries(Object.entries(prev.aiPunishmentConfigs).filter(([configId]) => configId !== config.id)),
    }));
  };

  const changeConfig = (config: AIPunishmentConfig, change: Partial<AIPunishmentConfig>) => {
    setAiModerationSettings((prev) => ({
      ...prev,
      aiPunishmentConfigs: { ...prev.aiPunishmentConfigs, [config.id]: { ...(prev.aiPunishmentConfigs[config.id] ?? config), ...change } },
    }));
  };

  const reports = (
    <SettingsLoadGate loads={canLoadPunishmentTypes ? [load, punishmentTypesQuery] : [load]}>
      <SettingsSections>
        <div className="space-y-5">
          <SwitchRow
            id="ai-review-enabled"
            label={t('settings.tickets.enableAIModeration')}
            hint={aiStatus !== undefined && !canToggleAiReview(aiModerationSettings.enableAIReview, aiStatus.ready) ? <ProviderNeeded /> : undefined}
            checked={aiModerationSettings.enableAIReview}
            disabled={!canModify || !canToggleAiReview(aiModerationSettings.enableAIReview, aiStatus?.ready === true)}
            onChange={(enableAIReview) => { setAiModerationSettings((prev) => ({ ...prev, enableAIReview })); }}
          />
          {aiModerationSettings.enableAIReview && (
            <SwitchRow
              id="ai-automated-actions"
              label={t('settings.tickets.enableAutomatedActions')}
              checked={aiModerationSettings.enableAutomatedActions}
              disabled={!canModify}
              onChange={(enableAutomatedActions) => { setAiModerationSettings((prev) => ({ ...prev, enableAutomatedActions })); }}
            />
          )}
        </div>
        {aiModerationSettings.enableAIReview && (
          <ListGroup
            title={t('settings.tickets.aiPunishmentTypes')}
            count={configs.length}
            actions={canModify && (
              <IconAction variant="secondary" icon={Plus} label={t('settings.tickets.addPunishmentType')} lockedReason={addableTypes.length === 0 ? t('settings.needs.moreTypes') : undefined} onClick={() => { setIsAddDialogOpen(true); }} />
            )}
          >
            <ListRows>
              {configs.map((config) => (
                <ListRow
                  key={config.id}
                  title={config.name || t('common.unknown')}
                  description={config.aiDescription}
                  onOpen={() => { setEditedConfig(config); }}
                  actions={(
                    <>
                      <div className="flex items-center pr-2">
                        <Switch
                          checked={config.enabled}
                          disabled={!canModify}
                          aria-label={config.name || t('common.unknown')}
                          onCheckedChange={(enabled) => { changeConfig(config, { enabled }); }}
                        />
                      </div>
                      {canModify && (
                        <>
                          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.tickets.editAIPunishmentConfig')} onClick={() => { setEditedConfig(config); }} />
                          <IconAction variant="secondary" icon={TrashSolid} label={t('settings.tickets.removeAIPunishmentTitle')} destructive onClick={() => { void removeConfig(config); }} />
                        </>
                      )}
                    </>
                  )}
                />
              ))}
            </ListRows>
          </ListGroup>
        )}
        {readiness !== null && (
          <VoiceReportsSection
            value={aiModerationSettings}
            readiness={readiness}
            acknowledgementNeeded={acknowledgementNeeded}
            dataFlowEditable={canModify && isSuperAdmin}
            policyEditable={canModify}
            onChange={setAiModerationSettings}
          />
        )}
      </SettingsSections>
    </SettingsLoadGate>
  );

  return (
    <div className="space-y-6">
      <AiWarnings />
      <SettingsTabs
        tabs={[
          { id: 'provider', label: t('settings.ai.provider'), disabled: !isSuperAdmin && aiStatus?.ready === false, content: <AiProviderSettings /> },
          { id: 'reports', label: t('settings.ai.tabs.reports'), invalid: draft.isDirty && !draft.isValid, content: reports },
        ]}
      />

      {isAddDialogOpen && (
        <AddAIPunishmentDialog
          punishmentTypes={addableTypes}
          onAdd={(type, aiDescription) => {
            const id = aiPunishmentConfigKey(type);
            if (id !== null) changeConfig({ id, name: type.name, aiDescription, enabled: true }, {});
            setIsAddDialogOpen(false);
          }}
          onClose={() => { setIsAddDialogOpen(false); }}
        />
      )}
      {editedConfig !== null && (
        <EditAIPunishmentDialog
          config={editedConfig}
          readOnly={!canModify}
          onSave={(aiDescription) => {
            changeConfig(editedConfig, { aiDescription });
            setEditedConfig(null);
          }}
          onClose={() => { setEditedConfig(null); }}
        />
      )}
      {confirmation.dialog}
    </div>
  );
};

function ProviderNeeded() {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const reason = t('settings.needs.aiProvider');
  return isSuperAdmin ? <SettingsTabLink tab="provider">{reason}</SettingsTabLink> : reason;
}

const TRANSCRIPTION_MODE_KEYS: Readonly<Record<ReportTranscriptionModeId, string>> = {
  off: 'settings.tickets.voice.mode.off',
  onOpen: 'settings.tickets.voice.mode.onOpen',
  auto: 'settings.tickets.voice.mode.auto',
};

interface VoiceReportsSectionProps {
  readonly value: AiModerationConfig;
  readonly readiness: AiVoiceReadiness;
  readonly acknowledgementNeeded: boolean;
  readonly dataFlowEditable: boolean;
  readonly policyEditable: boolean;
  readonly onChange: (update: (previous: AiModerationConfig) => AiModerationConfig) => void;
}

const VoiceReportsSection = ({ value, readiness, acknowledgementNeeded, dataFlowEditable, policyEditable, onChange }: VoiceReportsSectionProps) => {
  const { t } = useTranslation();
  const { voice } = value;
  const ownerOnly = useOwnerOnlyHint();
  const transcribing = voice.reportTranscription !== 'off';
  const changeVoice = (change: Partial<AiModerationConfig['voice']>) => {
    onChange((previous) => ({ ...previous, voice: { ...previous.voice, ...change } }));
  };
  return (
    <SettingsSection title={t('settings.tickets.voice.title')}>
      <Field label={t('settings.tickets.voice.mode.label')}
        hint={ownerOnly ?? (!readiness.transcriptionReady && <SetupLink page="transcription">{t('settings.needs.transcription')}</SetupLink>)}>
        {(control) => (
          <Select
            value={voice.reportTranscription}
            disabled={!dataFlowEditable || (!readiness.transcriptionReady && !transcribing)}
            onValueChange={(chosen) => {
              const mode = REPORT_TRANSCRIPTION_MODES.find((candidate) => candidate === chosen);
              if (mode === undefined) return;
              changeVoice(mode === 'off'
                ? { reportTranscription: mode, analyzeVoiceReports: false, allowAutomatedActionsFromVoice: false }
                : { reportTranscription: mode });
            }}
          >
            <SelectTrigger {...control} className="w-full max-w-xs" data-testid="ai-voice-transcription-mode">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {REPORT_TRANSCRIPTION_MODES.map((mode) => (
                <SelectItem key={mode} value={mode}>{t(TRANSCRIPTION_MODE_KEYS[mode])}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
      </Field>
      {acknowledgementNeeded && (
        <Notice variant="warning">
          <div className="space-y-2">
            <p>{t('settings.tickets.voice.warning')}</p>
            <div className="flex items-center gap-2">
              <Checkbox
                id="ai-voice-acknowledge"
                checked={value.acknowledgeReportTranscription}
                disabled={!dataFlowEditable}
                onCheckedChange={(checked) => { onChange((previous) => ({ ...previous, acknowledgeReportTranscription: checked === true })); }}
              />
              <Label htmlFor="ai-voice-acknowledge">{t('settings.tickets.voice.acknowledge')}</Label>
            </div>
          </div>
        </Notice>
      )}
      {transcribing && value.enableAIReview && (
        <SwitchRow
          id="ai-voice-analysis"
          label={t('settings.tickets.voice.analyze')}
          hint={ownerOnly ?? (readiness.transcriptionReady && !readiness.voiceAnalysisReady ? <ProviderNeeded /> : undefined)}
          checked={voice.analyzeVoiceReports}
          disabled={!dataFlowEditable || (!readiness.voiceAnalysisReady && !voice.analyzeVoiceReports)}
          onChange={(checked) => {
            changeVoice(checked ? { analyzeVoiceReports: true } : { analyzeVoiceReports: false, allowAutomatedActionsFromVoice: false });
          }}
        />
      )}
      {transcribing && value.enableAIReview && voice.analyzeVoiceReports && value.enableAutomatedActions && (
        <SwitchRow
          id="ai-voice-actions"
          label={t('settings.tickets.voice.automatedActions')}
          hint={readiness.transcriptionReady && !readiness.voiceActionsSupported ? t('settings.needs.voiceActions') : undefined}
          checked={voice.allowAutomatedActionsFromVoice}
          disabled={!policyEditable || (!readiness.voiceActionsSupported && !voice.allowAutomatedActionsFromVoice)}
          onChange={(allowAutomatedActionsFromVoice) => { changeVoice({ allowAutomatedActionsFromVoice }); }}
        />
      )}
    </SettingsSection>
  );
};

const AiDescriptionField = ({ value, onChange }: { value: string; onChange: (value: string) => void }) => {
  const { t } = useTranslation();
  return (
    <Field label={t('settings.tickets.aiDescription')}>
      {(control) => (
        <Textarea {...control} rows={5} placeholder={t('settings.tickets.aiDescriptionPlaceholder')} value={value}
          onChange={(event) => { onChange(event.target.value); }} />
      )}
    </Field>
  );
};

interface AddAIPunishmentDialogProps {
  punishmentTypes: PunishmentType[];
  onAdd: (punishmentType: PunishmentType, aiDescription: string) => void;
  onClose: () => void;
}

const AddAIPunishmentDialog = ({ punishmentTypes, onAdd, onClose }: AddAIPunishmentDialogProps) => {
  const { t } = useTranslation();
  const [typeId, setTypeId] = useState('');
  const [description, setDescription] = useState('');
  const selected = punishmentTypes.find((type) => String(type.id) === typeId);
  return (
    <SettingsEditorDialog
      title={t('settings.tickets.addPunishmentType')}
      complete={selected !== undefined && description.trim() !== ''}
      readOnly={false}
      onSave={() => { if (selected !== undefined) onAdd(selected, description.trim()); }}
      onClose={onClose}
    >
      <Field label={t('settings.tickets.selectPunishmentType')}>
        {(control) => (
          <Select value={typeId} onValueChange={setTypeId}>
            <SelectTrigger {...control}>
              <SelectValue placeholder={t('settings.tickets.choosePunishmentType')} />
            </SelectTrigger>
            <SelectContent className="max-h-60 overflow-y-auto">
              {punishmentTypes.map((type) => <SelectItem key={type.id} value={String(type.id)}>{type.name}</SelectItem>)}
            </SelectContent>
          </Select>
        )}
      </Field>
      <AiDescriptionField value={description} onChange={setDescription} />
    </SettingsEditorDialog>
  );
};

interface EditAIPunishmentDialogProps {
  config: AIPunishmentConfig;
  readOnly: boolean;
  onSave: (aiDescription: string) => void;
  onClose: () => void;
}

const EditAIPunishmentDialog = ({ config, readOnly, onSave, onClose }: EditAIPunishmentDialogProps) => {
  const [description, setDescription] = useState(config.aiDescription);
  return (
    <SettingsEditorDialog title={config.name} complete={description.trim() !== ''} readOnly={readOnly}
      onSave={() => { onSave(description.trim()); }} onClose={onClose}>
      <AiDescriptionField value={description} onChange={setDescription} />
    </SettingsEditorDialog>
  );
};

export default TicketAiModerationSettings;
