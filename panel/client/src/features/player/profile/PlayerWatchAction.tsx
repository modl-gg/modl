import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { useLiveWatchList, useWatchPlayer, watchFailure } from '@/features/settings/moderation/live-moderation/live-moderation';
import { describeError } from '@/api/http-error';
import { inclusiveRangeOf, maxLengthOf } from '@/api/proto-bounds';
import { wholeNumberInRange } from '@/lib/whole-number';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { WatchPlayerRequestSchema } from '@proto/modl/v1/live_moderation_pb.ts';

const HOURS = inclusiveRangeOf(WatchPlayerRequestSchema.field.hours);
const MAX_REASON_LENGTH = maxLengthOf(WatchPlayerRequestSchema.field.reason);

const WATCH_FAILURE_KEYS = {
  limit: 'player.watch.limit',
  full: 'player.watch.full',
} as const;

function WatchForm({ minecraftUuid, onDone }: { minecraftUuid: string; onDone: () => void }) {
  const { t } = useTranslation();
  const [hours, setHours] = useState('24');
  const [reason, setReason] = useState('');
  const watch = useWatchPlayer();
  const validHours = wholeNumberInRange(hours, HOURS);
  const ready = validHours !== null && reason.trim() !== '' && !watch.isPending;
  const refusal = watch.isError ? watchFailure(watch.error) : null;
  const failure = watch.isError
    ? (refusal === null ? describeError(watch.error, t('player.watch.failed')) : t(WATCH_FAILURE_KEYS[refusal]))
    : null;
  return (
    <form
      className="flex flex-wrap items-end gap-3"
      onSubmit={(event) => {
        event.preventDefault();
        if (validHours === null) return;
        watch.mutate({ minecraftUuid, hours: validHours, reason: reason.trim() }, { onSuccess: onDone });
      }}
    >
      <Field label={t('player.watch.hours')} error={validHours === null ? t('player.watch.hoursRange', { min: HOURS.min, max: HOURS.max }) : null}>
        {(control) => (
          <Input {...control} type="number" inputMode="numeric" min={HOURS.min} max={HOURS.max} step={1} value={hours} className="max-w-24"
            onChange={(event) => { setHours(event.target.value); }} />
        )}
      </Field>
      <Field label={t('common.reason')}>
        {(control) => (
          <Input {...control} value={reason} maxLength={MAX_REASON_LENGTH} className="max-w-xs"
            onChange={(event) => { setReason(event.target.value); }} />
        )}
      </Field>
      <Button type="submit" size="sm" disabled={!ready}>{t('player.watch.confirm')}</Button>
      <Button type="button" size="sm" variant="ghost" onClick={onDone}>{t('common.cancel')}</Button>
      {failure !== null && <Notice variant="error" announce className="w-full">{failure}</Notice>}
    </form>
  );
}

export function PlayerWatchAction({ minecraftUuid }: { minecraftUuid: string }) {
  const { t } = useTranslation();
  const watchList = useLiveWatchList();
  const [open, setOpen] = useState(false);
  const watchedUntil = watchList.data?.entries.find((entry) => entry.minecraftUuid === minecraftUuid)?.expiresAt ?? null;
  if (open) return <WatchForm minecraftUuid={minecraftUuid} onDone={() => { setOpen(false); }} />;
  return (
    <div className="flex flex-wrap items-center gap-3">
      <Button type="button" size="sm" variant="secondary" onClick={() => { setOpen(true); }}>{t('player.watch.action')}</Button>
      <p className="text-sm text-muted-foreground" aria-live="polite">
        {watchedUntil !== null && t('player.watch.until', { time: formatDateWithTime(watchedUntil) })}
      </p>
    </div>
  );
}
