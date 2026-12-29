import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useModifyPunishment } from '@/features/punishment/punishments';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { apiErrorCode, describeError } from '@/api/http-error';
import {
  canShorten,
  endsEarlierWith,
  PUNISHMENT_ENDED_CODE,
  SHORTENING_NEEDS_PARDON_CODE,
  type ModificationType,
} from '@/features/punishment/punishment-actions';
import type { DurationUnit } from '@/features/punishment/punishment-durations';
import { DURATION_UNIT_OPTIONS, findDurationUnit } from '@/features/punishment/issue/punishment-preview';
import { durationToMilliseconds, type PunishmentFormDuration } from '@/features/punishment/issue/punishment-request';
import { positiveWholeNumberOf } from '@/lib/whole-number';
import type { PunishmentHistoryEntry } from '@/features/player/profile/player-profile';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Checkbox } from '@/components/ui/Checkbox';
import { Textarea } from '@/components/ui/Textarea';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { ActionFormPanel } from './ActionFormPanel';

interface ModifyPunishmentFormProps {
  readonly playerId: string;
  readonly entry: PunishmentHistoryEntry;
  readonly modifications: readonly ModificationType[];
  readonly now: number;
  readonly onClose: () => void;
}

const DEFAULT_DURATION_UNIT: DurationUnit = 'minutes';

const MODIFICATION_LABEL_KEYS = {
  MANUAL_DURATION_CHANGE: 'player.changeDuration',
  MANUAL_PARDON: 'player.pardon',
  SET_ALT_BLOCKING_TRUE: 'player.enableAltBlocking',
  SET_ALT_BLOCKING_FALSE: 'player.disableAltBlocking',
  SET_WIPING_TRUE: 'player.enableWiping',
  SET_WIPING_FALSE: 'player.disableWiping',
  SET_VOICE_MUTE_TRUE: 'voice.modify.enable',
  SET_VOICE_MUTE_FALSE: 'voice.modify.disable',
} as const satisfies Record<ModificationType, string>;

const REFUSAL_KEYS: ReadonlyMap<string, string> = new Map([
  [SHORTENING_NEEDS_PARDON_CODE, 'player.shorteningNeedsPardon'],
  [PUNISHMENT_ENDED_CODE, 'player.punishmentEnded'],
]);

const PERMANENT_DURATION_VALUE = 0;

function requestedDuration(isPermanent: boolean, amountText: string, unit: DurationUnit): PunishmentFormDuration | null {
  if (isPermanent) return { value: PERMANENT_DURATION_VALUE, unit };
  const value = positiveWholeNumberOf(amountText);
  return value === null ? null : { value, unit };
}

export function ModifyPunishmentForm({ playerId, entry, modifications, now, onClose }: ModifyPunishmentFormProps) {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const modifyPunishment = useModifyPunishment();
  const [modificationType, setModificationType] = useState<ModificationType | null>(null);
  const [durationText, setDurationText] = useState('');
  const [isPermanent, setIsPermanent] = useState(false);
  const [durationUnit, setDurationUnit] = useState<DurationUnit>(DEFAULT_DURATION_UNIT);
  const [reason, setReason] = useState('');
  const fieldId = useId();
  const isDurationChange = modificationType === 'MANUAL_DURATION_CHANGE';
  const newDuration = isDurationChange ? requestedDuration(isPermanent, durationText, durationUnit) : null;
  const newDurationMs = newDuration === null ? null : durationToMilliseconds(newDuration);
  const shorteningRefused = newDurationMs !== null && !canShorten(hasPermission)
    && endsEarlierWith(entry.punishment, newDurationMs, now);
  const canSubmit = modificationType !== null
    && reason.trim() !== ''
    && (!isDurationChange || newDuration !== null)
    && !shorteningRefused
    && !modifyPunishment.isPending;

  const submit = () => {
    if (modificationType === null) return;
    modifyPunishment.mutate({
      uuid: playerId,
      punishmentId: entry.punishment.id,
      modificationType,
      reason: reason.trim(),
      newDurationMs: newDurationMs ?? undefined,
    }, {
      onSuccess: () => {
        toast({ title: t('player.punishmentModified') });
        onClose();
      },
      onError: (error) => {
        const refusalKey = REFUSAL_KEYS.get(apiErrorCode(error) ?? '');
        const description = refusalKey === undefined ? describeError(error, t('common.unknownError')) : t(refusalKey);
        toast({ title: t('player.modifyPunishmentFailed'), description, variant: 'destructive' });
      },
    });
  };

  return (
    <ActionFormPanel
      title={t('player.modifyPunishment')}
      submitLabel={t('player.applyModification')}
      canSubmit={canSubmit}
      onSubmit={submit}
      onCancel={onClose}
    >
      <div className="space-y-3">
        <div className="space-y-1.5">
          <Label htmlFor={`${fieldId}-type`}>{t('player.modificationType')}</Label>
          <Select
            value={modificationType ?? ''}
            onValueChange={(value) => setModificationType(modifications.find((type) => type === value) ?? null)}
          >
            <SelectTrigger id={`${fieldId}-type`}>
              <SelectValue placeholder={t('player.selectModType')} />
            </SelectTrigger>
            <SelectContent>
              {modifications.map((type) => (
                <SelectItem key={type} value={type}>{t(MODIFICATION_LABEL_KEYS[type])}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {isDurationChange && (
          <div className="flex items-center gap-2">
            <Checkbox
              id={`${fieldId}-permanent`}
              checked={isPermanent}
              onCheckedChange={(checked) => { setIsPermanent(checked === true); }}
            />
            <Label htmlFor={`${fieldId}-permanent`} className="font-normal">{t('punishment.permanent')}</Label>
          </div>
        )}
        {isDurationChange && !isPermanent && (
          <div className="grid grid-cols-2 gap-2">
            <div className="space-y-1.5">
              <Label htmlFor={`${fieldId}-duration`}>{t('player.newDuration')}</Label>
              <Input
                id={`${fieldId}-duration`}
                type="number"
                min="1"
                step="1"
                inputMode="numeric"
                placeholder={t('player.durationAmountPlaceholder')}
                value={durationText}
                aria-invalid={durationText !== '' && newDuration === null}
                onChange={(event) => { setDurationText(event.target.value); }}
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor={`${fieldId}-unit`}>{t('player.unit')}</Label>
              <Select
                value={durationUnit}
                onValueChange={(value) => setDurationUnit(findDurationUnit(value)?.value ?? DEFAULT_DURATION_UNIT)}
              >
                <SelectTrigger id={`${fieldId}-unit`}>
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {DURATION_UNIT_OPTIONS.map((unit) => (
                    <SelectItem key={unit.value} value={unit.value}>{t(unit.labelKey)}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
        )}
        {shorteningRefused && (
          <p className="text-sm text-destructive-text">{t('player.shorteningNeedsPardon')}</p>
        )}
        <div className="space-y-1.5">
          <Label htmlFor={`${fieldId}-reason`}>{t('common.reason')}</Label>
          <Textarea
            id={`${fieldId}-reason`}
            className="h-16 resize-none"
            value={reason}
            onChange={(event) => setReason(event.target.value)}
          />
        </div>
      </div>
    </ActionFormPanel>
  );
}
