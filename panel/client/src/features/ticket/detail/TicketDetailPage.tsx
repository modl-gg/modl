import { useEffect, useRef, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { ArrowLeft } from 'lucide-react';
import PageContainer from '@/components/ui/PageContainer';
import { AppealPunishmentCard } from '@/features/ticket/detail/AppealPunishmentCard';
import { AutomodEpisodes } from '@/features/ticket/detail/AutomodEpisodes';
import { TicketAiAnalysis } from '@/features/ticket/detail/TicketAiAnalysis';
import { TicketChatLog } from '@/features/ticket/detail/TicketChatLog';
import { ConversationPage } from '@/features/ticket/detail/ConversationPage';
import { LastMessageRow } from '@/features/ticket/detail/LastMessageRow';
import { TicketConversation } from '@/features/ticket/detail/TicketConversation';
import { useConversationView } from '@/features/ticket/detail/use-conversation-view';
import { useTicketConversation } from '@/features/ticket/detail/use-ticket-conversation';
import { TicketNotesPanel, type NoteDraft } from '@/features/ticket/detail/TicketNotesPanel';
import { TicketReplayCard } from '@/features/ticket/detail/TicketReplayCard';
import { TicketVoiceSection } from '@/features/ticket/detail/TicketVoiceSection';
import { TicketDetails } from '@/features/ticket/detail/TicketDetails';
import { TicketHeader } from '@/features/ticket/detail/TicketHeader';
import { openedFromTicketList } from '@/features/ticket/list/ticket-list-return';
import { ticketCategoryOf, ticketIdOfRouteSegment, ticketOpenStateOf } from '@/features/ticket/ticket-view';
import { Button } from '@/components/ui/Button';
import { StepSlide } from '@/components/ui/Slide';
import { Skeleton } from '@/components/ui/Skeleton';
import { TooltipProvider } from '@/components/ui/Tooltip';
import { usePermissions } from '@/app/session/use-permissions';
import { ticketNoteAccess } from '@/app/session/permissions';
import { offersAppealTools } from '@/features/ticket/ticket-categories';
import { usePanelTicket, type PanelTicket } from '@/features/ticket/tickets';
import { invalidateQueryKeys } from '@/api/invalidating-mutation';
import { TICKET_UPDATES_QUERY_ROOTS } from '@/features/ticket/ticket-query-keys';
import { usePunishmentTypes } from '@/features/punishment/punishments';
import { queryClient } from '@/api/query-client';

const CONVERSATION_CARD_CLASS = 'sticky top-14 -mb-8 hidden h-[calc(100dvh-5rem-var(--window-dock-height,0px))] min-w-0 flex-col overflow-x-clip rounded-xl bg-field lg:flex';

function ticketIdOfPath(path: string): string {
  return ticketIdOfRouteSegment(path.split('/').at(-1) ?? '');
}

function TicketColumn({ back, children }: { back: ReactNode; children: ReactNode }) {
  return (
    <div className="min-w-0 space-y-4">
      {back}
      <div className="space-y-8">{children}</div>
    </div>
  );
}

function TicketColumns({ back, children, conversation }: { back: ReactNode; children: ReactNode; conversation: ReactNode }) {
  return (
    <div className="grid items-start gap-x-10 lg:grid-cols-2">
      <TicketColumn back={back}>{children}</TicketColumn>
      <div className={CONVERSATION_CARD_CLASS}>{conversation}</div>
    </div>
  );
}

function TicketLoadingSkeleton({ back }: { back: ReactNode }) {
  return (
    <TicketColumns back={back} conversation={null}>
      <Skeleton className="h-7 w-64" />
      <Skeleton className="h-16 w-full rounded-xl lg:hidden" />
      <div className="space-y-3">
        <Skeleton className="h-5 w-full" />
        <Skeleton className="h-5 w-full" />
        <Skeleton className="h-5 w-3/4" />
      </div>
    </TicketColumns>
  );
}

interface TicketProblemProps {
  title: string;
  description: string;
  actionLabel: string;
  onAction: () => void;
}

function TicketProblem({ title, description, actionLabel, onAction }: TicketProblemProps) {
  return (
    <div className="flex justify-center items-center py-16 text-center">
      <div className="flex flex-col items-center gap-1">
        <h3 className="text-base font-semibold">{title}</h3>
        <p className="text-sm text-muted-foreground">{description}</p>
        <Button variant="secondary" size="sm" className="mt-3" onClick={onAction}>
          {actionLabel}
        </Button>
      </div>
    </div>
  );
}

function TicketWorkspace({ ticket, back }: { ticket: PanelTicket; back: ReactNode }) {
  const { canReadPunishmentTypes, userPermissions } = usePermissions();
  const { data: punishmentTypes = [] } = usePunishmentTypes({ enabled: canReadPunishmentTypes });
  const conversation = useTicketConversation(ticket);
  const view = useConversationView(ticket.id);
  const lastStepRef = useRef<number | null>(null);
  const [noteDraft, setNoteDraft] = useState<NoteDraft | null>(null);
  const noteAccess = ticketNoteAccess(userPermissions);
  const showsNotes = noteAccess.canView || noteAccess.canAdd;
  const category = ticketCategoryOf(ticket);

  if (view.isOpen) {
    return (
      <ConversationPage ticket={ticket} step={1} lastStepRef={lastStepRef} onBack={view.close}>
        <TicketConversation ticket={ticket} conversation={conversation} />
      </ConversationPage>
    );
  }

  const details = (
    <>
      <TicketHeader ticket={ticket} category={category} />
      {view.isSeparatePage && <LastMessageRow ticket={ticket} conversation={conversation} onOpen={view.open} />}
      <TicketDetails ticket={ticket} category={category} />
      {offersAppealTools(category) && ticket.appealPunishmentId !== undefined && (
        <AppealPunishmentCard punishmentId={ticket.appealPunishmentId} />
      )}
      <TicketReplayCard media={ticket.media} />
      <TicketVoiceSection media={ticket.media} />
      {category === 'chat' && ticket.chatMessages.length > 0 && <TicketChatLog lines={ticket.chatMessages} />}
      {ticket.automod && (
        <AutomodEpisodes ticketId={ticket.id} closed={ticketOpenStateOf(ticket) === 'Closed'} punishmentTypes={punishmentTypes} />
      )}
      {ticket.aiAnalysis !== null && (
        <TicketAiAnalysis
          ticketId={ticket.id}
          reportedPlayerUuid={ticket.reportedPlayerUuid}
          analysis={ticket.aiAnalysis}
          chatMessages={ticket.chatMessages}
          isClosed={ticketOpenStateOf(ticket) === 'Closed'}
          punishmentTypes={punishmentTypes}
        />
      )}
      {showsNotes && (
        <TicketNotesPanel ticketId={ticket.id} notes={ticket.notes} canView={noteAccess.canView} canAdd={noteAccess.canAdd} draft={noteDraft} onDraftChange={setNoteDraft} />
      )}
    </>
  );

  if (view.isSeparatePage) {
    return (
      <StepSlide step={0} lastStepRef={lastStepRef}>
        <TicketColumn back={back}>{details}</TicketColumn>
      </StepSlide>
    );
  }

  return (
    <TicketColumns back={back} conversation={<TicketConversation ticket={ticket} conversation={conversation} />}>
      {details}
    </TicketColumns>
  );
}

const TicketDetail = () => {
  const { t } = useTranslation();
  const [path, setLocation] = useLocation();
  const ticketId = ticketIdOfPath(path);
  const { data: ticket, isLoading, isLoadingError, refetch } = usePanelTicket(ticketId);
  const loadedTicketId = ticket?.id;
  const backToTickets = () => {
    if (openedFromTicketList(window.history.state)) {
      window.history.back();
      return;
    }
    setLocation('/panel/tickets');
  };

  useEffect(() => {
    if (loadedTicketId) {
      void invalidateQueryKeys(queryClient, TICKET_UPDATES_QUERY_ROOTS);
    }
  }, [loadedTicketId]);

  const back = (
    <Button variant="ghost" size="sm" className="-ml-3 gap-1 text-muted-foreground" onClick={backToTickets}>
      <ArrowLeft className="h-4 w-4" />
      {t('ticket.backToTickets')}
    </Button>
  );

  return (
    <TooltipProvider>
      <PageContainer>
        {isLoading && <TicketLoadingSkeleton back={back} />}

        {isLoadingError && (
          <>
            {back}
            <TicketProblem
              title={t('ticket.loadFailed')}
              description={t('ticket.loadFailedDesc')}
              actionLabel={t('common.tryAgain')}
              onAction={() => {
                void refetch();
              }}
            />
          </>
        )}

        {ticket === null && (
          <>
            {back}
            <TicketProblem
              title={t('ticket.notFound')}
              description={t('ticket.notFoundDesc', { id: ticketId })}
              actionLabel={t('ticket.backToTickets')}
              onAction={backToTickets}
            />
          </>
        )}

        {ticket && <TicketWorkspace key={ticket.id} ticket={ticket} back={back} />}
      </PageContainer>
    </TooltipProvider>
  );
};

export default TicketDetail;
