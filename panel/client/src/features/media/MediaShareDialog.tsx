import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Ban, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Notice } from '@/components/ui/Notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useNow } from '@/lib/time/use-now';
import { toast } from '@/components/ui/use-toast';
import {
  DEFAULT_SHARE_EXPIRY,
  useCreateMediaShare,
  useMediaShares,
  useRevokeMediaShare,
  type CreatedMediaShare,
  type MediaShare,
  type ShareExpiryChoice,
} from '@/features/media/media-shares';
import { apiErrorCode } from '@/api/http-error';
import type { MediaKindId } from '@/features/media/media-kind';
import { isShareActive, isShareRevoked } from '@/features/media/media-share-state';
import { formatDateWithTime } from '@/lib/time/date-utils';

const SHARE_EXPIRY_TICK_MS = 30_000;

const EXPIRY_LABEL_KEYS: Readonly<Record<ShareExpiryChoice, string>> = {
  'one-day': 'media.share.expiry.oneDay',
  'seven-days': 'media.share.expiry.sevenDays',
  'thirty-days': 'media.share.expiry.thirtyDays',
  never: 'media.share.expiry.never',
};

const TITLE_KEYS: Readonly<Record<MediaKindId, string>> = {
  replay: 'media.share.title.replay',
  voice: 'media.share.title.voice',
};

const REVOKE_DESCRIPTION_KEYS: Readonly<Record<MediaKindId, string>> = {
  replay: 'media.share.revokeDescription.replay',
  voice: 'media.share.revokeDescription.voice',
};

const CREATE_FAILURE_KEYS: ReadonlyMap<string, string> = new Map([
  ['MEDIA_SHARE_LIMIT', 'media.share.limitReached'],
  ['REPLAY_NOT_FOUND', 'media.share.missing'],
  ['VOICE_CLIP_NOT_FOUND', 'media.share.missing'],
  ['RATE_LIMITED', 'media.share.rateLimited'],
]);

function isExpiryChoice(choices: readonly ShareExpiryChoice[], value: string): value is ShareExpiryChoice {
  return choices.some((choice) => choice === value);
}

function CreatedLink({ created }: { created: CreatedMediaShare }) {
  const { t } = useTranslation();
  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <Input
          readOnly
          value={created.url}
          aria-label={t('media.share.link')}
          className="font-mono text-xs"
          onFocus={(event) => { event.currentTarget.select(); }}
        />
        <CopyButton value={created.url} label={t('media.copyLink')} failureMessage={t('media.copyLinkFailed')} />
      </div>
      <p className="text-xs text-muted-foreground">{t('media.share.shownOnce')}</p>
    </div>
  );
}

function ShareState({ share, now }: { share: MediaShare; now: number }) {
  const { t } = useTranslation();
  if (share.revokedAt !== null) return <span className="text-muted-foreground">{t('media.share.revoked')}</span>;
  if (!isShareActive(share, now)) return <span className="text-muted-foreground">{t('media.share.expired')}</span>;
  return null;
}

function ShareRow({ share, now, revoking, onRevoke }: { share: MediaShare; now: number; revoking: boolean; onRevoke: (share: MediaShare) => void }) {
  const { t } = useTranslation();
  const active = isShareActive(share, now);
  const details = [
    share.expiresAt === null ? t('media.share.neverExpires') : t('media.share.expires', { date: formatDateWithTime(new Date(share.expiresAt)) }),
    t('media.share.views', { count: share.viewCount }),
    share.lastViewedAt === null ? null : t('media.share.lastViewed', { date: formatDateWithTime(new Date(share.lastViewedAt)) }),
  ].filter((part) => part !== null);

  return (
    <li className="flex items-center gap-3 px-3 py-2.5">
      <div className={active ? 'min-w-0 flex-1 space-y-0.5' : 'min-w-0 flex-1 space-y-0.5 opacity-60'}>
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
          <span className="font-medium">{share.createdBy || t('common.unknown')}</span>
          <span className="text-muted-foreground">{formatDateWithTime(new Date(share.createdAt))}</span>
          <ShareState share={share} now={now} />
        </div>
        <p className="text-xs text-muted-foreground">{details.join(' · ')}</p>
      </div>
      {active && (
        <IconAction icon={Ban} label={t('media.share.revoke')} destructive disabled={revoking} onClick={() => { onRevoke(share); }} />
      )}
    </li>
  );
}

function ShareList({ kind, mediaId }: { kind: MediaKindId; mediaId: string }) {
  const { t } = useTranslation();
  const shares = useMediaShares(kind, mediaId);
  const revoke = useRevokeMediaShare(kind, mediaId);
  const confirmation = useConfirmation();
  const now = useNow(SHARE_EXPIRY_TICK_MS);

  const confirmRevoke = async (share: MediaShare) => {
    const confirmed = await confirmation.confirm({
      title: t('media.share.revokeTitle'),
      description: t(REVOKE_DESCRIPTION_KEYS[kind]),
      action: t('media.share.revoke'),
      destructive: true,
    });
    if (!confirmed) return;
    revoke.mutate(share.id, {
      onError: () => {
        toast({ title: t('toast.error'), description: t('media.share.revokeFailed'), variant: 'destructive' });
      },
    });
  };

  if (shares.isPending) return <div className="flex justify-center py-4"><LoadingSpinner className="h-5 w-5 text-muted-foreground" /></div>;
  if (shares.isLoadingError) {
    return (
      <div className="flex items-center justify-between gap-3">
        <Notice variant="error" announce className="flex-1">{t('media.share.loadFailed')}</Notice>
        <Button type="button" variant="secondary" size="sm" onClick={() => { void shares.refetch(); }}>{t('common.retry')}</Button>
      </div>
    );
  }
  if (shares.data.shares.length === 0) return null;

  return (
    <>
      <ul className="max-h-72 divide-y overflow-y-auto rounded-md border">
        {shares.data.shares.map((share) => (
          <ShareRow key={share.id} share={share} now={now} revoking={revoke.isPending} onRevoke={(target) => { void confirmRevoke(target); }} />
        ))}
      </ul>
      {confirmation.dialog}
    </>
  );
}

function ShareCreator({ kind, mediaId }: { kind: MediaKindId; mediaId: string }) {
  const { t } = useTranslation();
  const [expiry, setExpiry] = useState<ShareExpiryChoice>(DEFAULT_SHARE_EXPIRY);
  const [created, setCreated] = useState<CreatedMediaShare | null>(null);
  const createShare = useCreateMediaShare(kind, mediaId);
  const shares = useMediaShares(kind, mediaId);
  const createdOpen = created !== null && !isShareRevoked(created.share.id, shares.data?.shares);
  const choices = shares.data?.expiries ?? [];

  const submit = () => {
    createShare.mutate(expiry, {
      onSuccess: setCreated,
      onError: (error) => {
        const key = CREATE_FAILURE_KEYS.get(apiErrorCode(error) ?? '') ?? 'media.share.createFailed';
        toast({ title: t('toast.error'), description: t(key), variant: 'destructive' });
      },
    });
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center gap-2">
        <Select value={expiry} onValueChange={(value) => { if (isExpiryChoice(choices, value)) setExpiry(value); }}>
          <SelectTrigger aria-label={t('media.share.expiry.label')} className="w-44">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {choices.map((choice) => <SelectItem key={choice} value={choice}>{t(EXPIRY_LABEL_KEYS[choice])}</SelectItem>)}
          </SelectContent>
        </Select>
        <Button type="button" disabled={createShare.isPending || !choices.includes(expiry)} onClick={submit}>
          {createShare.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
          {t('media.share.create')}
        </Button>
      </div>
      {createdOpen && <CreatedLink created={created} />}
    </div>
  );
}

interface MediaShareDialogProps {
  kind: MediaKindId;
  mediaId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onCloseAutoFocus: (event: Event) => void;
}

export function MediaShareDialog({ kind, mediaId, open, onOpenChange, onCloseAutoFocus }: MediaShareDialogProps) {
  const { t } = useTranslation();
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent aria-describedby={undefined} className="max-w-lg" onCloseAutoFocus={onCloseAutoFocus}>
        <DialogHeader>
          <DialogTitle>{t(TITLE_KEYS[kind])}</DialogTitle>
        </DialogHeader>
        <div className="min-w-0 space-y-5">
          <ShareCreator kind={kind} mediaId={mediaId} />
          <ShareList kind={kind} mediaId={mediaId} />
        </div>
      </DialogContent>
    </Dialog>
  );
}
