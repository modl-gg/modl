import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AutomodEpisodeDecision,
  AutomodEpisodeSource,
  AutomodEpisodesResponseSchema,
  type AutomodEpisode,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { protoFetch, sendWithoutBody } from '@/api/proto-fetch';
import { tsToIso } from '@/api/proto-ui';
import { PANEL_TICKETS_PATH, automodEpisodesQueryKey } from '../ticket-query-keys';

export type AutomodDecisionId = 'pending' | 'agreed' | 'disagreed' | 'unreviewed';

export interface AutomodVoiceQuoteValue {
  clipId: string;
  speakerUuid: string;
  lineKey: string;
}

export interface AutomodEvidenceValue {
  key: string;
  username: string | null;
  text: string;
  sentAt: string | null;
  serverName: string;
  bySubject: boolean;
  voice: AutomodVoiceQuoteValue | null;
}

export interface AutomodEpisodeValue {
  id: string;
  openedAt: string | null;
  voice: boolean;
  outcomeTarget: string;
  decision: AutomodDecisionId;
  evidence: AutomodEvidenceValue[];
  analysis: string | null;
  suggestedType: number | null;
  suggestedSeverity: string | null;
  decidedBy: string | null;
  punishmentId: string | null;
}

export interface AutomodEpisodesValue {
  episodes: AutomodEpisodeValue[];
  droppedEpisodes: number;
}

const EPISODE_DECISIONS: Record<AutomodEpisodeDecision, AutomodDecisionId> = {
  [AutomodEpisodeDecision.UNSPECIFIED]: 'pending',
  [AutomodEpisodeDecision.PENDING]: 'pending',
  [AutomodEpisodeDecision.AGREED]: 'agreed',
  [AutomodEpisodeDecision.DISAGREED]: 'disagreed',
  [AutomodEpisodeDecision.UNREVIEWED]: 'unreviewed',
};

function evidenceOf(episode: AutomodEpisode): AutomodEvidenceValue[] {
  return episode.evidence.flatMap((evidence, index): AutomodEvidenceValue[] => {
    const source = evidence.source;
    switch (source.case) {
      case 'chat':
        return [{
          key: `chat-${source.value.chatLogId}`,
          username: source.value.username ?? null,
          text: source.value.text,
          sentAt: tsToIso(source.value.sentAt),
          serverName: source.value.serverName,
          bySubject: source.value.bySubject,
          voice: null,
        }];
      case 'voice':
        return [{
          key: `voice-${source.value.clipId}-${source.value.speakerUuid}-${source.value.lineKey}-${String(index)}`,
          username: null,
          text: '',
          sentAt: null,
          serverName: '',
          bySubject: true,
          voice: { clipId: source.value.clipId, speakerUuid: source.value.speakerUuid, lineKey: source.value.lineKey },
        }];
      case undefined:
        return [];
    }
  });
}

function automodEpisodesPath(ticketId: string): string {
  return `${PANEL_TICKETS_PATH}/${encodeURIComponent(ticketId)}/automod-episodes`;
}

export function useAutomodEpisodes(ticketId: string) {
  return useQuery({
    queryKey: automodEpisodesQueryKey(ticketId),
    queryFn: async (): Promise<AutomodEpisodesValue> => {
      const response = await protoFetch(AutomodEpisodesResponseSchema, automodEpisodesPath(ticketId));
      return {
        droppedEpisodes: response.droppedEpisodes,
        episodes: response.episodes.map((episode) => ({
          id: episode.id,
          openedAt: tsToIso(episode.openedAt),
          voice: episode.source === AutomodEpisodeSource.VOICE,
          outcomeTarget: episode.outcomeTarget,
          decision: EPISODE_DECISIONS[episode.decision],
          evidence: evidenceOf(episode),
          analysis: episode.verdict?.analysis ?? null,
          suggestedType: episode.verdict?.suggestedAction?.punishmentTypeId ?? null,
          suggestedSeverity: episode.verdict?.suggestedAction?.severity ?? null,
          decidedBy: episode.decidedBy ?? null,
          punishmentId: episode.punishmentId ?? null,
        })),
      };
    },
    refetchOnWindowFocus: false,
  });
}

export function useDecideAutomodEpisode(ticketId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ episodeId, decision }: { episodeId: string; decision: 'apply' | 'dismiss' }) => {
      await sendWithoutBody('POST', `${automodEpisodesPath(ticketId)}/${encodeURIComponent(episodeId)}/${decision}`);
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: automodEpisodesQueryKey(ticketId) });
    },
  });
}
