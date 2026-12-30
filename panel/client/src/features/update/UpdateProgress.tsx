import { useEffect, useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { announcementRole, type AnnouncementVariant } from '@/components/ui/announcement-role';
import { Notice } from '@/components/ui/Notice';
import { Progress } from '@/components/ui/Progress';
import type { UpdateStatus } from '@/features/update/updates';

const TAKING_LONG_MS = 20 * 60 * 1000;
const CLOCK_TICK_MS = 10_000;

function useMillisecondsWaited(waiting: boolean): number {
  const [waited, setWaited] = useState(0);
  useEffect(() => {
    if (!waiting) return undefined;
    const started = Date.now();
    const timer = window.setInterval(() => {
      setWaited(Date.now() - started);
    }, CLOCK_TICK_MS);
    return () => {
      window.clearInterval(timer);
      setWaited(0);
    };
  }, [waiting]);
  return waiting ? waited : 0;
}

interface UpdateProgressProps {
  status: UpdateStatus;
  unreachable: boolean;
}

interface ProgressMessage {
  variant: AnnouncementVariant;
  text: string;
}

function useProgressMessage({ status, unreachable }: UpdateProgressProps): ProgressMessage | null {
  const { t } = useTranslation();
  const { stage, problem, targetVersion } = status.install;
  const restarting = stage === 'restarting' || (unreachable && (targetVersion !== null || status.rollout?.phase === 'restarting'));
  const waited = useMillisecondsWaited(restarting);
  if (restarting) {
    return waited > TAKING_LONG_MS
      ? { variant: 'warning', text: t('updates.progress.takingLong') }
      : { variant: 'info', text: t('updates.progress.restarting') };
  }
  if (stage === 'preparing') return { variant: 'info', text: t('updates.progress.preparing') };
  if (stage === 'failed') return { variant: 'error', text: t(`updates.failure.${problem ?? 'internal'}`) };
  return null;
}

function DownloadProgress({ status }: { status: UpdateStatus }) {
  const { t } = useTranslation();
  const downloadId = useId();
  const { stage, downloadPercent } = status.install;
  if (stage !== 'downloading') return null;
  return (
    <div className="space-y-1">
      <p id={downloadId} className="text-sm">{t('updates.progress.downloading', { percent: downloadPercent })}</p>
      <Progress aria-labelledby={downloadId} value={downloadPercent} />
    </div>
  );
}

export function UpdateProgress(props: UpdateProgressProps) {
  const message = useProgressMessage(props);
  if (message === null) return <DownloadProgress status={props.status} />;
  return <Notice variant={message.variant} announce>{message.text}</Notice>;
}

export function UpdateProgressText(props: UpdateProgressProps) {
  const message = useProgressMessage(props);
  if (message === null) return <DownloadProgress status={props.status} />;
  return (
    <p role={announcementRole(message.variant, true)} className={message.variant === 'error' ? 'text-destructive-text' : undefined}>{message.text}</p>
  );
}
