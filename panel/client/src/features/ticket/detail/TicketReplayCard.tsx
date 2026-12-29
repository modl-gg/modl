import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Card, CardContent } from '@/components/ui/Card';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { useOpenReplay } from '@/features/replay/use-replay-dialog';
import type { PanelTicketMedia } from '@/features/ticket/tickets';
import { formatDateWithTime } from '@/lib/time/date-utils';

export function TicketReplayCard({ media }: { media: readonly PanelTicketMedia[] }) {
  const { t } = useTranslation();
  const openReplay = useOpenReplay();
  const replays = media.filter((entry) => entry.kind === 'replay' && entry.status !== 'failed');
  if (replays.length === 0) return null;

  return (
    <Card className="shadow-card" data-ticket-replay>
      <CardContent className="space-y-2 py-3">
        <h3 className="text-sm font-medium">{t('ticket.replay.title')}</h3>
        <ul className="divide-y">
          {replays.map((replay) => (
            <li key={replay.id} className="flex items-center gap-3 py-2 text-sm">
              <span className="min-w-0 flex-1 truncate">{replay.targetName}</span>
              {replay.capturedAt !== null && (
                <span className="text-xs tabular-nums text-muted-foreground">{formatDateWithTime(replay.capturedAt)}</span>
              )}
              {replay.status === 'pending'
                ? <LoadingSpinner className="h-4 w-4 text-muted-foreground" />
                : (
                  <Button type="button" variant="secondary" size="sm" onClick={() => { openReplay(replay.id); }}>
                    {t('ticket.replay.view')}
                  </Button>
                )}
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  );
}
