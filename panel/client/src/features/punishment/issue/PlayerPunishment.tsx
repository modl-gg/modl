import type React from 'react';
import { useId, useState, type Dispatch, type SetStateAction } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Checkbox } from '@/components/ui/Checkbox';
import { EvidenceField } from '@/features/punishment/evidence/EvidenceField';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { Textarea } from '@/components/ui/Textarea';
import { FoldedSection } from '@/components/ui/FoldedSection';
import { SegmentedControl } from '@/components/ui/SegmentedControl';
import { Select, SelectContent, SelectGroup, SelectItem, SelectLabel, SelectTrigger, SelectValue } from '@/components/ui/Select';
import type { ProfileLoad } from '@/features/player/profile/use-player-profile';
import { toast } from '@/components/ui/use-toast';
import { useUploadingFields } from '@/features/media/use-uploading-fields';
import { useActivePunishmentSearch, usePunishmentPreview, type ActivePunishmentSearchResult } from '@/features/punishment/punishments';
import {
  hasStaffChosenDuration,
  isManualPunishment,
  punishmentOptionsLayout,
  reasonPlaceholderKey,
  requiresOnlinePlayer,
  type PunishmentOptionsLayout,
} from '@/features/punishment/manual-punishments';
import type { AttachableTicket } from '@/features/punishment/attachable-tickets';
import { refusalText } from '@/api/refusal-messages';
import {
  withEvidence,
  withNewEvidenceRow,
  withoutEvidenceRow,
  type PunishmentEvidenceRow,
} from '@/features/punishment/evidence/punishment-evidence-rows';
import {
  PUNISHMENT_FORM_ISSUE_KEYS,
  PunishmentFormError,
  durationInputValue,
  parseDurationInput,
  punishmentFormIssue,
  silentToggleState,
  voiceToggleState,
} from '@/features/punishment/issue/punishment-request';
import {
  DURATION_UNIT_OPTIONS,
  OFFENSE_LEVEL_OPTIONS,
  SEVERITY_OPTIONS,
  describePunishmentAction,
  findDurationUnit,
  isPermanentUntilIdentityChange,
  offenseLevelToApply,
  type PunishmentSelection,
  type PunishmentTypeConfig,
} from '@/features/punishment/issue/punishment-preview';
import {
  allPunishmentTypes as flattenPunishmentTypes,
  punishmentCategorySections,
  type PunishmentTypesByCategory,
} from '@/features/punishment/issue/punishment-categories';

export interface PlayerPunishmentData extends PunishmentSelection {
  selectedTypeOrdinal?: number | undefined;
  reason?: string | undefined;
  evidence?: PunishmentEvidenceRow[] | undefined;
  staffNotes?: string | undefined;
  altBlocking?: boolean | undefined;
  statWiping?: boolean | undefined;
  voiceMute?: boolean | undefined;
  silentPunishment?: boolean | undefined;
  attachReports?: string[] | undefined;
  banToLink?: string | undefined;
}

interface PlayerPunishmentProps {
  playerId?: string;
  isOnline: boolean;
  data: PlayerPunishmentData;
  onChange: Dispatch<SetStateAction<PlayerPunishmentData>>;
  onApply: (data: PlayerPunishmentData) => Promise<void>;
  punishmentTypesByCategory: PunishmentTypesByCategory;
  availableTickets?: readonly AttachableTicket[];
  ticketsLoad?: ProfileLoad | undefined;
  applyLabel?: (punishment: string) => string;
  children?: React.ReactNode;
}

type ManualDuration = NonNullable<PlayerPunishmentData['duration']>;

type TypeSpecificOptions = Required<Pick<
  PlayerPunishmentData,
  | 'selectedSeverity'
  | 'selectedOffenseLevel'
  | 'duration'
  | 'isPermanent'
  | 'altBlocking'
  | 'statWiping'
  | 'voiceMute'
  | 'silentPunishment'
  | 'banToLink'
>>;

const NO_TYPE_SPECIFIC_OPTIONS: TypeSpecificOptions = {
  selectedSeverity: undefined,
  selectedOffenseLevel: undefined,
  duration: undefined,
  isPermanent: false,
  altBlocking: false,
  statWiping: false,
  voiceMute: undefined,
  silentPunishment: undefined,
  banToLink: '',
};

const UNSET_DURATION: ManualDuration = { value: 1, unit: 'hours' };

const EMPTY_PUNISHMENT_FORM: PlayerPunishmentData = {
  ...NO_TYPE_SPECIFIC_OPTIONS,
  selectedTypeOrdinal: undefined,
  reason: '',
  evidence: [],
  staffNotes: '',
  attachReports: [],
};

function changesMoreOptions(data: PlayerPunishmentData): boolean {
  return data.altBlocking === true
    || data.statWiping === true
    || data.voiceMute !== undefined
    || data.silentPunishment !== undefined
    || Boolean(data.reason)
    || Boolean(data.staffNotes)
    || (data.evidence ?? []).length > 0
    || (data.attachReports ?? []).length > 0;
}

const PlayerPunishment: React.FC<PlayerPunishmentProps> = ({
  playerId,
  isOnline,
  data,
  onChange,
  onApply,
  punishmentTypesByCategory,
  availableTickets = [],
  ticketsLoad,
  applyLabel = (punishment) => punishment,
  children,
}) => {
  const { t } = useTranslation();
  const formId = useId();
  const [isApplying, setIsApplying] = useState(false);
  const [linkedBanSearch, setLinkedBanSearch] = useState('');
  const [linkedBanQuery, setLinkedBanQuery] = useState('');
  const linkedBanLookup = useActivePunishmentSearch(linkedBanQuery);
  const { isUploading, markUploading } = useUploadingFields();

  const allPunishmentTypes = flattenPunishmentTypes(punishmentTypesByCategory);

  const updateData = (updates: Partial<PlayerPunishmentData>) => {
    onChange((current) => ({ ...current, ...updates }));
  };

  const updateDuration = (change: Partial<ManualDuration>) => {
    onChange((current) => ({ ...current, duration: { ...(current.duration ?? UNSET_DURATION), ...change } }));
  };

  const updateEvidence = (changed: (rows: readonly PunishmentEvidenceRow[]) => PunishmentEvidenceRow[]) => {
    onChange((current) => ({ ...current, evidence: changed(current.evidence ?? []) }));
  };

  const linkReport = (ticketId: string, linked: boolean) => {
    onChange((current) => {
      const others = (current.attachReports ?? []).filter((id) => id !== ticketId);
      return { ...current, attachReports: linked ? [...others, ticketId] : others };
    });
  };

  const currentPunishmentType = data.selectedTypeOrdinal === undefined
    ? undefined
    : allPunishmentTypes.find((type) => type.ordinal === data.selectedTypeOrdinal);
  const levelToApply = (offenderStatus: string | undefined) => currentPunishmentType === undefined
    ? undefined
    : offenseLevelToApply(currentPunishmentType, data.selectedOffenseLevel, offenderStatus);
  const { data: punishmentPreview } = usePunishmentPreview(playerId, currentPunishmentType?.ordinal, levelToApply(undefined));
  const appliedSelection: PlayerPunishmentData = {
    ...data,
    selectedOffenseLevel: levelToApply(punishmentPreview?.offenderStatus),
  };

  const getSelectedSeverityPreview = () => {
    if (!punishmentPreview) return null;
    if (currentPunishmentType?.singleSeverityPunishment) {
      return punishmentPreview.singleSeverity ?? null;
    }
    switch (data.selectedSeverity) {
      case 'Lenient':
        return punishmentPreview.lenient ?? null;
      case 'Regular':
        return punishmentPreview.regular ?? null;
      case 'Aggravated':
        return punishmentPreview.aggravated ?? null;
      case undefined:
        return null;
    }
  };

  const clearLinkedBanSearch = () => {
    setLinkedBanSearch('');
    setLinkedBanQuery('');
  };

  const resetAfterApply = () => {
    clearLinkedBanSearch();
    updateData(EMPTY_PUNISHMENT_FORM);
  };

  const applyPunishment = async () => {
    if (!currentPunishmentType) return;
    setIsApplying(true);
    try {
      await onApply(appliedSelection);
      resetAfterApply();
      toast({ title: t('punishment.applied') });
    } catch (error) {
      const issueKeys = error instanceof PunishmentFormError ? PUNISHMENT_FORM_ISSUE_KEYS[error.issue] : null;
      toast({
        title: issueKeys === null ? t('punishment.applyFailed') : t(issueKeys.title),
        description: issueKeys === null ? refusalText(error, t, t('common.unknownError')) : t(issueKeys.description),
        variant: "destructive",
      });
    } finally {
      setIsApplying(false);
    }
  };

  const handleApplyPunishment = () => {
    void applyPunishment();
  };

  const selectType = (value: string) => {
    const type = allPunishmentTypes.find(({ ordinal }) => String(ordinal) === value);
    if (type === undefined) return;
    clearLinkedBanSearch();
    updateData({ ...NO_TYPE_SPECIFIC_OPTIONS, selectedTypeOrdinal: type.ordinal });
  };

  const selectLinkedBan = (punishment: ActivePunishmentSearchResult) => {
    updateData({ banToLink: punishment.id });
    setLinkedBanSearch(punishment.id);
    setLinkedBanQuery('');
  };

  const resolvePunishmentTypeName = (result: ActivePunishmentSearchResult): string => {
    const ordinal = result.typeOrdinal;
    const match = allPunishmentTypes.find((type) => type.ordinal === ordinal || type.id === ordinal);
    return match?.name ?? String(ordinal);
  };

  const renderTypeSelection = () => (
    <div className="space-y-2">
      <Label htmlFor={`${formId}-type`}>{t('punishment.type')}</Label>
      <Select value={currentPunishmentType === undefined ? '' : String(currentPunishmentType.ordinal)} onValueChange={selectType}>
        <SelectTrigger id={`${formId}-type`}>
          <SelectValue placeholder={t('settings.tickets.choosePunishmentType')} />
        </SelectTrigger>
        <SelectContent>
          {punishmentCategorySections(punishmentTypesByCategory).map((section) => (
            <SelectGroup key={section.labelKey}>
              <SelectLabel>{t(section.labelKey)}</SelectLabel>
              {section.types.map((type) => (
                <SelectItem key={type.name} value={String(type.ordinal)} disabled={requiresOnlinePlayer(type.name) && !isOnline}>
                  {type.name}
                </SelectItem>
              ))}
            </SelectGroup>
          ))}
        </SelectContent>
      </Select>
    </div>
  );

  const renderSegmented = <T extends string>(
    label: string,
    value: T | undefined,
    options: readonly { readonly value: T; readonly labelKey: string }[],
    onSelect: (value: T) => void,
  ) => (
    <div className="space-y-2">
      <Label>{label}</Label>
      <SegmentedControl
        label={label}
        value={value}
        options={options.map((option) => ({ value: option.value, label: t(option.labelKey) }))}
        onValueChange={onSelect}
      />
    </div>
  );

  const hidesSeverityControls = (punishmentType: PunishmentTypeConfig) =>
    isManualPunishment(punishmentType.name) || isPermanentUntilIdentityChange(punishmentType);

  const renderSeveritySelection = (punishmentType: PunishmentTypeConfig) => {
    if (hidesSeverityControls(punishmentType) || punishmentType.singleSeverityPunishment) return null;

    return renderSegmented(t('punishment.severity'), data.selectedSeverity, SEVERITY_OPTIONS, (selectedSeverity) => updateData({ selectedSeverity }));
  };

  const renderOffenseSelection = (punishmentType: PunishmentTypeConfig) => {
    if (hidesSeverityControls(punishmentType) || !punishmentType.singleSeverityPunishment) return null;

    return renderSegmented(
      t('punishment.status'),
      appliedSelection.selectedOffenseLevel,
      OFFENSE_LEVEL_OPTIONS.map((level) => ({ value: level.id, labelKey: level.labelKey })),
      (selectedOffenseLevel) => updateData({ selectedOffenseLevel }),
    );
  };

  const renderDurationControls = (punishmentType: PunishmentTypeConfig) => {
    if (!hasStaffChosenDuration(punishmentType.name)) return null;

    const permanentCheckboxId = `${formId}-permanent`;
    const durationInputId = `${formId}-duration`;

    return (
      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <Label htmlFor={durationInputId}>{t('punishment.duration')}</Label>
          <div className="flex items-center">
            <Checkbox
              id={permanentCheckboxId}
              checked={data.isPermanent ?? false}
              onCheckedChange={(checked) => {
                updateData({
                  isPermanent: checked === true,
                  duration: checked === true ? undefined : { value: 24, unit: 'hours' }
                });
              }}
            />
            <label
              htmlFor={permanentCheckboxId}
              className="text-sm ml-2"
            >
              {t('punishment.permanent')}
            </label>
          </div>
        </div>

        {!data.isPermanent && (
          <div className="flex gap-2">
            <Input
              id={durationInputId}
              type="number"
              className="flex-1"
              value={durationInputValue(data.duration?.value)}
              onChange={(e) => updateDuration({ value: parseDurationInput(e.target.value) })}
              min={1}
            />
            <Select
              value={data.duration?.unit ?? UNSET_DURATION.unit}
              onValueChange={(value) => {
                const unit = findDurationUnit(value);
                if (unit) updateDuration({ unit: unit.value });
              }}
            >
              <SelectTrigger className="w-32" aria-label={t('punishment.duration')}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {DURATION_UNIT_OPTIONS.map(unit => (
                  <SelectItem key={unit.value} value={unit.value}>{t(unit.labelKey)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        )}
      </div>
    );
  };

  const renderOptionCheckbox = (
    name: string,
    checked: boolean | undefined,
    onCheckedChange: (checked: boolean) => void,
    label: string,
    description?: string,
    disabled = false
  ) => (
    <div key={name} className="flex items-start gap-2">
      <Checkbox
        id={`${formId}-${name}`}
        className="mt-0.5"
        checked={checked ?? false}
        disabled={disabled}
        onCheckedChange={(state) => onCheckedChange(state === true)}
      />
      <div className="grid gap-0.5">
        <Label htmlFor={`${formId}-${name}`} className="font-normal">{label}</Label>
        {description !== undefined && <p className="text-xs text-muted-foreground">{description}</p>}
      </div>
    </div>
  );

  const renderLinkedBanSearch = () => (
    <div className="space-y-3">
      <div className="space-y-2">
        <Label htmlFor={`${formId}-linked-ban-search`}>{t('punishment.searchToLink')}</Label>
        <div className="relative">
          <Input
            id={`${formId}-linked-ban-search`}
            placeholder={t('punishment.linkedBanSearchPlaceholder')}
            value={linkedBanSearch}
            onChange={(e) => {
              setLinkedBanSearch(e.target.value);
              setLinkedBanQuery(e.target.value);
              updateData({ banToLink: '' });
            }}
          />
          {linkedBanLookup.state === 'settled' && linkedBanLookup.results.length > 0 && (
            <div className="absolute top-full left-0 right-0 z-10 bg-popover text-popover-foreground rounded-md max-h-32 overflow-y-auto">
              {linkedBanLookup.results.map((punishment) => (
                <button
                  type="button"
                  key={punishment.id}
                  className="block w-full p-2 text-left hover:bg-muted border-b last:border-b-0"
                  onClick={() => selectLinkedBan(punishment)}
                >
                  <span className="block text-sm font-medium">{punishment.id}</span>
                  <span className="block text-xs text-muted-foreground">
                    {[punishment.playerName, resolvePunishmentTypeName(punishment), punishment.status].filter(Boolean).join(' · ')}
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
        {linkedBanLookup.state === 'failed' && (
          <LoadFailure className="py-2" message={t('search.failed')} onRetry={linkedBanLookup.retry} />
        )}
        {data.banToLink && (
          <p className="text-xs text-muted-foreground">{t('punishment.selectedLinkedBan', { id: data.banToLink })}</p>
        )}
      </div>
    </div>
  );

  const configuredTypeOptions = (punishmentType: PunishmentTypeConfig): React.ReactNode[] => {
    const options: React.ReactNode[] = [];
    if (punishmentType.canBeAltBlocking) {
      options.push(renderOptionCheckbox('altBlocking', data.altBlocking, (checked) => updateData({ altBlocking: checked }), t('punishment.altBlocking'), t('punishment.altBlockingDesc')));
    }
    if (punishmentType.canBeStatWiping) {
      options.push(renderOptionCheckbox('statWiping', data.statWiping, (checked) => updateData({ statWiping: checked }), t('punishment.statWiping'), t('punishment.statWipingDesc')));
    }
    const voiceMute = voiceToggleState(data, punishmentType);
    if (voiceMute !== undefined) {
      options.push(renderOptionCheckbox('voiceMute', voiceMute, (checked) => updateData({ voiceMute: checked }), t('voice.option')));
    }
    return options;
  };

  const renderSilentOption = (punishmentType: PunishmentTypeConfig) => {
    const silent = silentToggleState(data, punishmentType);
    return renderOptionCheckbox('silentPunishment', silent, (checked) => updateData({ silentPunishment: checked }), t('punishment.silent'), t('punishment.silentDesc'), silent === undefined);
  };

  const renderOptions = (punishmentType: PunishmentTypeConfig, layout: PunishmentOptionsLayout) => (
    <fieldset className="space-y-2">
      <legend className="mb-2 text-sm font-medium">{t('punishment.options')}</legend>
      <div className="space-y-2">
        {layout.kind === 'configured' && configuredTypeOptions(punishmentType)}
        {renderSilentOption(punishmentType)}
      </div>
    </fieldset>
  );

  const renderTicketSelection = () => {
    if (ticketsLoad !== undefined && ticketsLoad.error !== null) {
      return (
        <fieldset>
          <legend className="mb-1 text-sm font-medium">{t('punishment.linkTickets')}</legend>
          <LoadFailure
            className="py-2"
            message={refusalText(ticketsLoad.error, t, t('common.unknownError'))}
            retrying={ticketsLoad.retrying}
            onRetry={ticketsLoad.retry}
          />
        </fieldset>
      );
    }
    if (availableTickets.length === 0) return null;
    const attachedReports = data.attachReports ?? [];

    return (
      <fieldset className="space-y-2">
        <legend className="mb-1 text-sm font-medium">{t('punishment.linkTickets')}</legend>
        <p className="text-xs text-muted-foreground">{t('punishment.linkTicketsDesc')}</p>
        <div className="space-y-1.5 max-h-32 overflow-y-auto">
          {availableTickets.map(ticket => (
            <div key={ticket.id} className="flex items-center gap-2">
              <Checkbox
                id={`${formId}-ticket-${ticket.id}`}
                checked={attachedReports.includes(ticket.id)}
                onCheckedChange={(checked) => linkReport(ticket.id, checked === true)}
              />
              <label htmlFor={`${formId}-ticket-${ticket.id}`} className="text-sm cursor-pointer flex-1">
                <span className="font-medium">{ticket.id}</span>
                <span className="text-muted-foreground ml-2">{ticket.subject || ticket.type}</span>
              </label>
            </div>
          ))}
        </div>
      </fieldset>
    );
  };

  const renderReasonField = (punishmentType: PunishmentTypeConfig) => {
    const placeholderKey = reasonPlaceholderKey(punishmentType.name);
    if (placeholderKey === null) return null;

    return (
      <div className="space-y-2">
        <Label htmlFor={`${formId}-reason`}>{t('punishment.reason')}</Label>
        <Textarea
          id={`${formId}-reason`}
          className="min-h-[60px]"
          placeholder={t(placeholderKey)}
          value={data.reason ?? ''}
          onChange={(e) => updateData({ reason: e.target.value })}
        />
      </div>
    );
  };

  const renderEvidenceFields = () => (
    <div className="space-y-2">
      <Label>{t('punishment.evidence')}</Label>

      <div className="space-y-2">
        {(data.evidence ?? []).map((row) => (
          <EvidenceField
            key={row.key}
            entry={row}
            label={t('punishment.evidence')}
            playerId={playerId}
            onTextChange={(text) => updateEvidence((rows) => withEvidence(rows, row.key, { text }))}
            onFileChange={(file) => updateEvidence((rows) => withEvidence(rows, row.key, { file }))}
            onUploadingChange={(uploading) => markUploading(row.key, uploading)}
          >
            <Button
              variant="secondary"
              size="sm"
              onClick={() => updateEvidence((rows) => withoutEvidenceRow(rows, row.key))}
            >
              {t('common.remove')}
            </Button>
          </EvidenceField>
        ))}

        <Button
          variant="secondary"
          size="sm"
          onClick={() => updateEvidence(withNewEvidenceRow)}
        >
          {t('player.addEvidence')}
        </Button>
      </div>
    </div>
  );

  const renderTextFields = (punishmentType: PunishmentTypeConfig) => (
    <>
      {renderReasonField(punishmentType)}
      {renderEvidenceFields()}
      <div className="space-y-2">
        <Label htmlFor={`${formId}-staff-notes`}>{t('punishment.staffNotes')}</Label>
        <Textarea
          id={`${formId}-staff-notes`}
          className="min-h-[60px]"
          value={data.staffNotes ?? ''}
          onChange={(e) => updateData({ staffNotes: e.target.value })}
        />
      </div>
    </>
  );

  const renderRequiredFields = (punishmentType: PunishmentTypeConfig) => (
    <>
      {renderSeveritySelection(punishmentType)}
      {renderOffenseSelection(punishmentType)}
      {renderDurationControls(punishmentType)}
      {punishmentOptionsLayout(punishmentType.name).kind === 'linkedBanSearch' && renderLinkedBanSearch()}
    </>
  );

  const renderMoreOptions = (punishmentType: PunishmentTypeConfig) => (
    <FoldedSection
      label={t('punishment.moreOptions')}
      keepOpen={changesMoreOptions(data) || isUploading || (ticketsLoad !== undefined && ticketsLoad.error !== null)}
    >
      <div className="space-y-4">
        {renderOptions(punishmentType, punishmentOptionsLayout(punishmentType.name))}
        {renderTextFields(punishmentType)}
        {renderTicketSelection()}
      </div>
    </FoldedSection>
  );

  const punishmentAction = describePunishmentAction(currentPunishmentType, data, getSelectedSeverityPreview(), t);

  return (
    <div className="space-y-4">
      {renderTypeSelection()}
      {currentPunishmentType && renderRequiredFields(currentPunishmentType)}
      {children}
      {currentPunishmentType && renderMoreOptions(currentPunishmentType)}

      <Button
        onClick={handleApplyPunishment}
        disabled={isApplying || isUploading || currentPunishmentType === undefined || punishmentFormIssue(data, currentPunishmentType) !== null}
        className="h-auto min-h-10 w-full whitespace-normal"
      >
        {isApplying ? t('punishment.applying') : applyLabel(punishmentAction)}
      </Button>
      {!isOnline && currentPunishmentType !== undefined && (
        <p className="text-xs text-muted-foreground text-center">
          {t('punishment.offlineTimerNotice')}
        </p>
      )}
    </div>
  );
};

export default PlayerPunishment;
