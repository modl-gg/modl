import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Card, CardContent } from '@/components/ui/Card';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { useOpenVoiceClip } from '@/features/voice/use-voice-dialog';
import { formatClipTime } from '@/features/voice/audio/voice-lanes';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import type { PanelTicketMedia } from '@/features/ticket/tickets';

export function TicketVoiceSection({ media }: { media: readonly PanelTicketMedia[] }) {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const openVoiceClip = useOpenVoiceClip();
  const clips = media.filter((entry) => entry.kind === 'voice' && entry.status !== 'failed');
  if (clips.length === 0 || !hasPermission(PERMISSIONS.VOICE_LISTEN)) return null;

  return (
    <Card className="shadow-card" data-ticket-voice>
      <CardContent className="space-y-2 py-3">
        <h3 className="text-sm font-medium">{t('ticket.voice.title')}</h3>
        <ul className="divide-y">
          {clips.map((clip) => (
            <li key={clip.id} className="flex items-center gap-3 py-2 text-sm" data-ticket-voice-clip>
              <span className="min-w-0 flex-1 truncate">{clip.targetName}</span>
              <span className="font-mono text-xs tabular-nums text-muted-foreground">{formatClipTime(clip.durationMs)}</span>
              <span className="w-20 text-right text-xs text-muted-foreground">{t('ticket.voice.tracks', { count: clip.trackCount })}</span>
              {clip.status === 'pending'
                ? <LoadingSpinner className="h-4 w-4 text-muted-foreground" />
                : (
                  <Button type="button" variant="secondary" size="sm" onClick={() => { openVoiceClip(clip.id); }}>
                    {t('ticket.voice.listen')}
                  </Button>
                )}
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  );
}
