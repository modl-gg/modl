import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Label } from '@/components/ui/Label';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { Switch } from '@/components/ui/Switch';
import { VoiceReasonDialog } from '@/features/voice/VoiceReasonDialog';
import { toast } from '@/components/ui/use-toast';
import { useExportVoiceData, usePurgeVoiceData, useSetVoiceExempt, useVoiceExempt } from '@/features/voice/voice-data';
import { refusalText } from '@/api/refusal-messages';
import { saveBlob } from '@/lib/browser/save-blob';
import { ProfileSection } from './ProfileSection';

type VoiceDataAction = 'export' | 'purge' | 'exempt' | 'unexempt';

export function PlayerVoiceData({ playerId, playerName }: { readonly playerId: string; readonly playerName: string }) {
  const { t } = useTranslation();
  const exemptId = useId();
  const [action, setAction] = useState<VoiceDataAction | null>(null);
  const exempt = useVoiceExempt(playerId);
  const setExempt = useSetVoiceExempt(playerId);
  const exportData = useExportVoiceData(playerId);
  const purgeData = usePurgeVoiceData(playerId);

  const failed = () => {
    toast({ title: t('toast.error'), description: t('voiceClip.failure.action'), variant: 'destructive' });
  };
  const finish = () => { setAction(null); };

  const submit = (reason: string) => {
    switch (action) {
      case 'export':
        exportData.mutate(reason, {
          onSuccess: (archive) => {
            saveBlob(archive, `voice-data-${playerName || playerId}.zip`);
            finish();
          },
          onError: failed,
        });
        return;
      case 'purge':
        purgeData.mutate(reason, {
          onSuccess: (purged) => {
            const counts = { deleted: purged.deletedClips, rewritten: purged.rewrittenClips, preserved: purged.preservedClips };
            if (purged.failedClips > 0) {
              toast({ title: t('voiceClip.data.purgedPartly', { ...counts, failed: purged.failedClips }), variant: 'destructive' });
            } else {
              toast({ title: t('voiceClip.data.purged', counts) });
            }
            finish();
          },
          onError: failed,
        });
        return;
      case 'exempt':
      case 'unexempt':
        setExempt.mutate({ exempt: action === 'exempt', reason }, { onSuccess: finish, onError: failed });
        return;
      case null:
        return;
    }
  };

  const titles: Readonly<Record<VoiceDataAction, string>> = {
    export: t('voiceClip.data.export'),
    purge: t('voiceClip.data.purge'),
    exempt: t('voiceClip.data.exempt'),
    unexempt: t('voiceClip.data.unexempt'),
  };

  return (
    <ProfileSection title={t('voiceClip.data.title')}>
      <div className="space-y-4 pt-2" data-player-voice-data>
        {exempt.isLoadingError ? (
          <LoadFailure
            message={refusalText(exempt.error, t, t('common.unknownError'))}
            retrying={exempt.isFetching}
            onRetry={() => { void exempt.refetch(); }}
          />
        ) : (
          <div className="flex items-center justify-between gap-4">
            <Label htmlFor={exemptId}>{t('voiceClip.data.exempt')}</Label>
            <Switch
              id={exemptId}
              checked={exempt.data === true}
              disabled={exempt.data === undefined || setExempt.isPending}
              onCheckedChange={(checked) => { setAction(checked ? 'exempt' : 'unexempt'); }}
            />
          </div>
        )}
        <div className="flex flex-wrap gap-2">
          <Button type="button" variant="secondary" size="sm" onClick={() => { setAction('export'); }}>{titles.export}</Button>
          <Button type="button" variant="secondary" size="sm" className="text-destructive-text" onClick={() => { setAction('purge'); }}>
            {titles.purge}
          </Button>
        </div>
        {action !== null && (
          <VoiceReasonDialog
            title={t('voiceClip.data.dialogTitle', { action: titles[action], player: playerName || playerId })}
            action={titles[action]}
            destructive={action === 'purge'}
            pending={exportData.isPending || purgeData.isPending || setExempt.isPending}
            onSubmit={submit}
            onClose={finish}
          />
        )}
      </div>
    </ProfileSection>
  );
}
