import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { useOpenReplay } from '@/components/replays/use-replay-dialog';
import type { PanelTicketMedia } from '@/hooks/data/tickets';
import { replayIdFromReference } from '@/lib/replay-reference';

function replayIdsOf(media: readonly PanelTicketMedia[], replayUrl: string): string[] {
  const attached = media.filter((entry) => entry.kind === 'replay' && entry.status !== 'failed').map((entry) => entry.id);
  if (attached.length > 0) return attached;
  const referenced = replayIdFromReference(replayUrl, window.location.origin);
  return referenced === null ? [] : [referenced];
}

export function TicketReplayCard({ media, replayUrl }: { media: readonly PanelTicketMedia[]; replayUrl: string }) {
  const { t } = useTranslation();
  const openReplay = useOpenReplay();
  const replayIds = replayIdsOf(media, replayUrl);
  if (replayIds.length === 0) return null;

  return (
    <Card className="shadow-card">
      <CardContent className="space-y-2 py-3">
        {replayIds.map((replayId) => (
          <div key={replayId} className="flex items-center justify-between gap-3">
            <p className="text-sm font-medium">{t('ticket.replay.title')}</p>
            <Button type="button" variant="outline" size="sm" onClick={() => { openReplay(replayId); }}>
              {t('ticket.replay.view')}
            </Button>
          </div>
        ))}
      </CardContent>
    </Card>
  );
}
