import { useTranslation } from 'react-i18next';
import type { PunishmentType } from '@proto/modl/v1/settings_pb.ts';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { severityLabel } from '@/features/punishment/PunishmentLevelBadges';
import { toast } from '@/components/ui/use-toast';
import { usePermissions } from '@/app/session/use-permissions';
import {
  useApplyTicketAiSuggestion,
  useDismissTicketAiSuggestion,
  type PanelTicketAiAnalysis,
  type PanelTicketAiQuote,
  type PanelTicketChatLine,
} from '@/features/ticket/tickets';
import { useConfirmAutomatedPunishment, usePunishmentById } from '@/features/punishment/punishments';
import { VoiceQuoteLine } from './VoiceQuoteLine';
import { quotedRange } from './quoted-range';
import { toastFailure } from '@/api/failure-toast';
import { apiErrorCode, describeError } from '@/api/http-error';
import { aiDecisionAccess, canListenToVoice, canViewPlayers } from '@/app/session/permissions';
import { formatDateWithTime } from '@/lib/time/date-utils';

const SUGGESTION_ERROR_KEYS: Readonly<Record<string, string>> = {
  AI_SUGGESTION_HANDLED: 'ticket.ai.errors.handled',
  AI_SUGGESTION_MISSING: 'ticket.ai.errors.missing',
  AI_SUGGESTION_PLAYER_INVALID: 'ticket.ai.errors.playerInvalid',
  AI_SUGGESTION_TYPE_INELIGIBLE: 'ticket.ai.errors.typeIneligible',
  PUNISHMENT_NOT_AWAITING_CONFIRMATION: 'ticket.ai.errors.notAwaitingConfirmation',
  TICKET_CLOSED: 'ticket.ai.errors.closed',
};

interface TicketAiAnalysisProps {
  ticketId: string;
  reportedPlayerUuid: string;
  analysis: PanelTicketAiAnalysis;
  chatMessages: readonly PanelTicketChatLine[];
  isClosed: boolean;
  punishmentTypes: readonly PunishmentType[];
}

type ChatQuote = Extract<PanelTicketAiQuote, { kind: 'chat' }>;

function quoteKey(quote: PanelTicketAiQuote): string {
  switch (quote.kind) {
    case 'chat':
      return `chat:${String(quote.lineIndex)}`;
    case 'voice':
      return `voice:${quote.clipId}:${quote.speakerUuid}:${quote.lineKey}`;
  }
}

function aiStatusKey(analysis: PanelTicketAiAnalysis): string {
  if (analysis.dismissed) return 'ticket.ai.dismissedStatus';
  return analysis.wasAppliedAutomatically ? 'ticket.ai.appliedAutomatically' : 'ticket.ai.appliedByStaff';
}

function useSuggestionFailure() {
  const { t } = useTranslation();
  return (error: unknown, fallbackKey: string): string => {
    const code = apiErrorCode(error);
    const key = code === null ? undefined : SUGGESTION_ERROR_KEYS[code];
    return key === undefined ? describeError(error, t(fallbackKey)) : t(key);
  };
}

function QuotedText({ text, quoted }: { text: string; quoted: string }) {
  const range = quotedRange(text, quoted);
  if (range === null) return <>{text}</>;
  return (
    <>
      {text.slice(0, range.start)}
      <span className="font-medium text-foreground">{text.slice(range.start, range.end)}</span>
      {text.slice(range.end)}
    </>
  );
}

function ChatQuoteLine({ quote, line }: { quote: ChatQuote; line: PanelTicketChatLine | undefined }) {
  return (
    <blockquote className="border-l-2 pl-3 text-sm text-muted-foreground wrap-anywhere" data-testid="ai-quote">
      {line === undefined ? quote.text : (
        <>
          {line.sender !== '' && <span className="font-semibold">{line.sender}: </span>}
          <QuotedText text={line.text} quoted={quote.text} />
        </>
      )}
    </blockquote>
  );
}

function AiQuote({ quote, chatMessages, canListen }: { quote: PanelTicketAiQuote; chatMessages: readonly PanelTicketChatLine[]; canListen: boolean }) {
  switch (quote.kind) {
    case 'chat':
      return <ChatQuoteLine quote={quote} line={chatMessages[quote.lineIndex]} />;
    case 'voice':
      return canListen ? <VoiceQuoteLine quote={quote} /> : null;
  }
}

function AiVerdict({ analysis, chatMessages }: { analysis: PanelTicketAiAnalysis; chatMessages: readonly PanelTicketChatLine[] }) {
  const { t } = useTranslation();
  const { userPermissions } = usePermissions();
  const canListen = canListenToVoice(userPermissions);
  return (
    <div className="space-y-2">
      <p className="text-sm">{analysis.analysis}</p>
      {analysis.quotes.map((quote) => (
        <AiQuote key={quoteKey(quote)} quote={quote} chatMessages={chatMessages} canListen={canListen} />
      ))}
      {analysis.unverified && (
        <p className="text-sm text-amber-600 dark:text-amber-400" data-testid="ai-unverified">{t('ticket.ai.unverified')}</p>
      )}
    </div>
  );
}

function AiSuggestionCard({ ticketId, reportedPlayerUuid, analysis, chatMessages, punishmentTypes }: Omit<TicketAiAnalysisProps, 'isClosed'>) {
  const { t } = useTranslation();
  const describeFailure = useSuggestionFailure();
  const applySuggestion = useApplyTicketAiSuggestion();
  const dismissSuggestion = useDismissTicketAiSuggestion();
  const analyzedOn = t('ticket.ai.analyzedOn', { date: formatDateWithTime(new Date(analysis.createdAt)) });
  const suggestedAction = analysis.suggestedAction;
  const suggestedTypeName = suggestedAction
    ? punishmentTypes.find((type) => type.ordinal === suggestedAction.punishmentTypeId)?.name ?? t('ticket.ai.unknownPunishment')
    : '';
  const busy = applySuggestion.isPending || dismissSuggestion.isPending;
  const { userPermissions } = usePermissions();
  const access = aiDecisionAccess(userPermissions, { suggestedType: suggestedAction?.punishmentTypeId ?? null, punished: false });

  const apply = () => {
    applySuggestion.mutate({ ticketId, reportedPlayerUuid }, {
      onSuccess: () => {
        toast({ title: t('toast.success'), description: t('ticket.aiApplied') });
      },
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: describeFailure(error, 'ticket.aiApplyFailed') });
      },
    });
  };

  const dismiss = () => {
    dismissSuggestion.mutate({ ticketId, reportedPlayerUuid, punishmentId: undefined }, {
      onSuccess: () => {
        toast({ title: t('toast.success'), description: t('ticket.aiDismissed') });
      },
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: describeFailure(error, 'ticket.aiDismissFailed') });
      },
    });
  };

  return (
    <Card className="shadow-card" data-testid="ai-analysis">
      <CardHeader>
        <CardTitle>{t('ticket.ai.suggestionTitle')}</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <AiVerdict analysis={analysis} chatMessages={chatMessages} />
        <div className="flex flex-wrap items-center justify-between gap-3 border-t pt-3">
          <div>
            <p className="text-sm font-medium">
              {suggestedAction
                ? t('ticket.ai.suggested', { name: suggestedTypeName, severity: severityLabel(suggestedAction.severity, t) })
                : t('ticket.ai.noActionRequired')}
            </p>
            <p className="text-xs text-muted-foreground">{analyzedOn}</p>
          </div>
          {suggestedAction && (
            <div className="flex gap-2">
              <Button size="sm" variant="secondary" disabled={busy || !access.apply} onClick={apply}>
                {t('ticket.ai.apply')}
              </Button>
              <Button size="sm" variant="ghost" disabled={busy || !access.dismiss} onClick={dismiss}>
                {t('ticket.ai.dismiss')}
              </Button>
            </div>
          )}
        </div>
      </CardContent>
    </Card>
  );
}

interface AutomatedActionReviewProps {
  ticketId: string;
  reportedPlayerUuid: string;
  analysis: PanelTicketAiAnalysis;
  chatMessages: readonly PanelTicketChatLine[];
  punishmentId: string;
}

function AutomatedActionReview({ ticketId, reportedPlayerUuid, analysis, chatMessages, punishmentId }: AutomatedActionReviewProps) {
  const { t } = useTranslation();
  const { userPermissions } = usePermissions();
  const access = aiDecisionAccess(userPermissions, { suggestedType: null, punished: true });
  const describeFailure = useSuggestionFailure();
  const viewsPunishment = canViewPlayers(userPermissions);
  const { data: punishment, isPending, isLoadingError, isFetching, refetch } = usePunishmentById(punishmentId, { enabled: viewsPunishment });
  const confirmPunishment = useConfirmAutomatedPunishment();
  const dismissSuggestion = useDismissTicketAiSuggestion();
  const playerUuid = punishment?.playerUuid ?? reportedPlayerUuid;
  const busy = confirmPunishment.isPending || dismissSuggestion.isPending;

  const confirm = () => {
    confirmPunishment.mutate({ uuid: playerUuid, punishmentId }, {
      onSuccess: () => {
        toast({ title: t('toast.success'), description: t('ticket.aiConfirmed') });
      },
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: describeFailure(error, 'ticket.aiConfirmFailed') });
      },
    });
  };

  const dismiss = () => {
    dismissSuggestion.mutate({ ticketId, reportedPlayerUuid: playerUuid, punishmentId }, {
      onSuccess: () => {
        toast({ title: t('toast.success'), description: t('ticket.aiDismissed') });
      },
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: describeFailure(error, 'ticket.aiDismissFailed') });
      },
    });
  };

  const settled = !isPending && !isLoadingError && punishment?.awaitingConfirmation !== true;
  if (!viewsPunishment || settled) {
    return <p className="text-sm text-muted-foreground">{t('ticket.ai.appliedAutomatically')}</p>;
  }

  return (
    <Card className="shadow-card" data-testid="ai-automated-review">
      <CardHeader>
        <CardTitle>{t('ticket.ai.appliedAutomatically')}</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <AiVerdict analysis={analysis} chatMessages={chatMessages} />
        {isPending && <LoadingSpinner className="h-5 w-5" />}
        {isLoadingError && (
          <LoadFailure message={t('ticket.appeal.loadFailed')} retrying={isFetching} onRetry={() => { void refetch(); }} />
        )}
        {punishment?.awaitingConfirmation === true && (
          <div className="flex justify-end gap-2 border-t pt-3">
            <Button size="sm" variant="secondary" disabled={busy || !access.confirm} onClick={confirm}>
              {t('ticket.ai.confirm')}
            </Button>
            <Button size="sm" variant="ghost" disabled={busy || !access.dismiss} onClick={dismiss}>
              {t('ticket.ai.dismiss')}
            </Button>
          </div>
        )}
      </CardContent>
    </Card>
  );
}

export function TicketAiAnalysis({ ticketId, reportedPlayerUuid, analysis, chatMessages, isClosed, punishmentTypes }: TicketAiAnalysisProps) {
  const { t } = useTranslation();
  if (analysis.wasAppliedAutomatically && !analysis.dismissed && analysis.punishmentId !== undefined) {
    return (
      <AutomatedActionReview
        ticketId={ticketId}
        reportedPlayerUuid={reportedPlayerUuid}
        analysis={analysis}
        chatMessages={chatMessages}
        punishmentId={analysis.punishmentId}
      />
    );
  }
  const settled = analysis.wasAppliedAutomatically || analysis.dismissed || Boolean(analysis.appliedBy);
  if (settled) {
    return <p className="text-sm text-muted-foreground">{t(aiStatusKey(analysis))}</p>;
  }
  if (isClosed) return null;
  return (
    <AiSuggestionCard
      ticketId={ticketId}
      reportedPlayerUuid={reportedPlayerUuid}
      analysis={analysis}
      chatMessages={chatMessages}
      punishmentTypes={punishmentTypes}
    />
  );
}
