import { useTranslation } from 'react-i18next';
import type { PunishmentType } from '@proto/modl/v1/settings_pb.ts';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { usePermissions } from '@/app/session/use-permissions';
import {
  useAutomodEpisodes,
  useDecideAutomodEpisode,
  type AutomodDecisionId,
  type AutomodEpisodeValue,
  type AutomodEvidenceValue,
} from '@/features/ticket/detail/automod-episodes';
import { toastFailure } from '@/api/failure-toast';
import { describeError } from '@/api/http-error';
import { aiDecisionAccess, canListenToVoice } from '@/app/session/permissions';
import { formatDateWithTime, formatTime } from '@/lib/time/date-utils';
import { VoiceQuoteLine } from './VoiceQuoteLine';

const DECISION_LABELS: Record<AutomodDecisionId, string | null> = {
  pending: null,
  agreed: 'ticket.automod.agreed',
  disagreed: 'ticket.automod.disagreed',
  unreviewed: 'ticket.automod.unreviewed',
};

const ALERT_TARGET_LABELS: Readonly<Record<string, string>> = {
  'self-harm': 'ticket.automod.selfHarm',
  threats: 'ticket.automod.threats',
};

interface EpisodeProps {
  ticketId: string;
  episode: AutomodEpisodeValue;
  targetName: string;
  actionable: boolean;
  closed: boolean;
}

function EvidenceLine({ line }: { line: AutomodEvidenceValue }) {
  const { t } = useTranslation();
  const { userPermissions } = usePermissions();
  if (line.voice !== null && canListenToVoice(userPermissions)) return <VoiceQuoteLine quote={line.voice} />;
  return (
    <p className={line.bySubject ? 'wrap-anywhere font-semibold' : 'wrap-anywhere text-muted-foreground'}>
      {line.sentAt !== null && <span className="mr-2 text-muted-foreground">{formatTime(new Date(line.sentAt))}</span>}
      {line.voice === null ? line.text : t('ticket.automod.voiceSegment')}
    </p>
  );
}

function Episode({ ticketId, episode, targetName, actionable, closed }: EpisodeProps) {
  const { t } = useTranslation();
  const { userPermissions, canCloseTickets } = usePermissions();
  const decide = useDecideAutomodEpisode(ticketId);
  const access = aiDecisionAccess(userPermissions, { suggestedType: episode.suggestedType, punished: episode.punishmentId !== null });
  const decision = DECISION_LABELS[episode.decision];
  const run = (choice: 'apply' | 'dismiss') => {
    decide.mutate({ episodeId: episode.id, decision: choice }, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: describeError(error, t('ticket.automod.decideFailed')) });
      },
    });
  };
  return (
    <li className="space-y-2 py-3" data-testid="automod-episode">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="text-sm font-medium">{targetName}</p>
        {episode.openedAt !== null && <p className="text-xs text-muted-foreground">{formatDateWithTime(new Date(episode.openedAt))}</p>}
      </div>
      <div className="space-y-0.5 rounded-lg bg-muted/50 p-3 font-mono text-sm">
        {episode.evidence.map((line) => <EvidenceLine key={line.key} line={line} />)}
      </div>
      {episode.analysis !== null && episode.analysis !== '' && <p className="text-sm text-muted-foreground">{episode.analysis}</p>}
      {decision !== null && (
        <p className="text-xs text-muted-foreground">
          {episode.decidedBy === null ? t(decision) : t('ticket.automod.decidedBy', { decision: t(decision), name: episode.decidedBy })}
        </p>
      )}
      {episode.decision === 'pending' && !closed && (
        <div className="flex gap-2">
          {episode.punishmentId !== null && (
            <Button size="sm" variant="secondary" disabled={decide.isPending || !canCloseTickets || !access.confirm} onClick={() => { run('apply'); }}>
              {t('ticket.automod.confirm')}
            </Button>
          )}
          {episode.punishmentId === null && actionable && episode.suggestedType !== null && (
            <Button size="sm" variant="secondary" disabled={decide.isPending || !access.apply} onClick={() => { run('apply'); }}>
              {t('ticket.automod.apply')}
            </Button>
          )}
          <Button size="sm" variant="ghost" disabled={decide.isPending || !access.dismiss} onClick={() => { run('dismiss'); }}>
            {t('ticket.automod.dismiss')}
          </Button>
        </div>
      )}
    </li>
  );
}

interface AutomodEpisodesProps {
  ticketId: string;
  closed: boolean;
  punishmentTypes: readonly PunishmentType[];
}

export function AutomodEpisodes({ ticketId, closed, punishmentTypes }: AutomodEpisodesProps) {
  const { t } = useTranslation();
  const episodes = useAutomodEpisodes(ticketId);
  const data = episodes.data;
  if (episodes.isLoadingError) {
    return (
      <Card className="shadow-card" data-testid="automod-episodes">
        <CardContent>
          <LoadFailure message={describeError(episodes.error, t('common.unknownError'))} retrying={episodes.isFetching} onRetry={() => { void episodes.refetch(); }} />
        </CardContent>
      </Card>
    );
  }
  if (data === undefined || data.episodes.length === 0) return null;
  const nameOf = (target: string): { name: string; actionable: boolean } => {
    const alert = ALERT_TARGET_LABELS[target];
    if (alert !== undefined) return { name: t(alert), actionable: false };
    const type = punishmentTypes.find((candidate) => String(candidate.ordinal) === target);
    return type === undefined ? { name: target, actionable: false } : { name: type.name, actionable: true };
  };
  return (
    <Card className="shadow-card" data-testid="automod-episodes">
      <CardHeader className="pb-3">
        <CardTitle>{t('ticket.automod.title', { count: data.episodes.length })}</CardTitle>
      </CardHeader>
      <CardContent>
        <ul className="divide-y">
          {data.episodes.map((episode) => {
            const target = nameOf(episode.outcomeTarget);
            return (
              <Episode key={episode.id} ticketId={ticketId} episode={episode} targetName={target.name} actionable={target.actionable} closed={closed} />
            );
          })}
        </ul>
        {data.droppedEpisodes > 0 && (
          <p className="pt-3 text-xs text-muted-foreground">{t('ticket.automod.dropped', { count: data.droppedEpisodes })}</p>
        )}
      </CardContent>
    </Card>
  );
}
