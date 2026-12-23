import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { LoadingSpinner } from '@/components/ui/loading-spinner';
import { useOpenVoiceClip } from '@/components/voice/use-voice-dialog';
import { PERMISSIONS, usePermissions } from '@/hooks/use-permissions';
import type { PanelTicketMedia } from '@/hooks/data/tickets';

export function TicketVoiceSection({ media }: { media: readonly PanelTicketMedia[] }) {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const openVoiceClip = useOpenVoiceClip();
  const clips = media.filter((entry) => entry.kind === 'voice' && entry.status !== 'failed');
  if (clips.length === 0 || !hasPermission(PERMISSIONS.VOICE_LISTEN)) return null;

  return (
    <Card className="shadow-card" data-ticket-voice>
      <CardContent className="space-y-2 py-3">
        {clips.map((clip) => (
          <div key={clip.id} className="flex items-center justify-between gap-3">
            <p className="text-sm font-medium">{t('ticket.voice.title')}</p>
            {clip.status === 'pending'
              ? <LoadingSpinner className="h-4 w-4 text-muted-foreground" />
              : (
                <Button type="button" variant="outline" size="sm" onClick={() => { openVoiceClip(clip.id); }}>
                  {t('ticket.voice.listen')}
                </Button>
              )}
          </div>
        ))}
      </CardContent>
    </Card>
  );
}
