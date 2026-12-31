import { useEffect, useMemo, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { ArrowLeft, Link2 } from 'lucide-react';
import PageContainer from '@/components/ui/PageContainer';
import { PageSlide } from '@/components/ui/Slide';
import { AppealPunishmentCard } from '@/features/ticket/detail/AppealPunishmentCard';
import { AutomodEpisodes } from '@/features/ticket/detail/AutomodEpisodes';
import { TicketAiAnalysis } from '@/features/ticket/detail/TicketAiAnalysis';
import { TicketChatLog } from '@/features/ticket/detail/TicketChatLog';
import { TicketMessageItem } from '@/features/ticket/detail/TicketMessageItem';
import { TicketNotesPanel } from '@/features/ticket/detail/TicketNotesPanel';
import { TicketReopenForm } from '@/features/ticket/detail/TicketReopenForm';
import { TicketReplayCard } from '@/features/ticket/detail/TicketReplayCard';
import { TicketVoiceSection } from '@/features/ticket/detail/TicketVoiceSection';
import { TicketReplyComposer } from '@/features/ticket/detail/TicketReplyComposer';
import { TicketSummaryCard } from '@/features/ticket/detail/TicketSummaryCard';
import { offersPunishment } from '@/features/ticket/messages/quick-actions';
import { openedFromTicketList } from '@/features/ticket/list/ticket-list-return';
import { useQuickActions } from '@/features/ticket/detail/use-quick-actions';
import { useTicketReopen } from '@/features/ticket/detail/use-ticket-reopen';
import { useTicketReply } from '@/features/ticket/detail/use-ticket-reply';
import {
  TICKETS_PAGE_PATH,
  messageIdentityKey,
  ticketCategoryOf,
  ticketIdOfRouteSegment,
  ticketMessagesOf,
  ticketOpenStateOf,
  ticketsDepth,
} from '@/features/ticket/ticket-view';
import { Button } from '@/components/ui/Button';
import { CopyField } from '@/components/ui/CopyButton';
import { IconAction } from '@/components/ui/IconAction';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Popover';
import { Skeleton } from '@/components/ui/Skeleton';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { keyByContent } from '@/lib/stable-keys';
import { TooltipProvider } from '@/components/ui/Tooltip';
import { usePermissions } from '@/app/session/use-permissions';
import { PUNISHMENT_APPLY_PREFIX, ticketConversationAccess, ticketNoteAccess } from '@/app/session/permissions';
import { offersAppealTools } from '@/features/ticket/ticket-categories';
import { usePanelTicket, type PanelTicket } from '@/features/ticket/tickets';
import { invalidateQueryKeys } from '@/api/invalidating-mutation';
import { TICKET_UPDATES_QUERY_ROOTS } from '@/features/ticket/ticket-query-keys';
import { usePunishmentTypes } from '@/features/punishment/punishments';
import { useStaff } from '@/features/settings/staff/members/staff';
import { queryClient } from '@/api/query-client';

type TicketTab = 'conversation' | 'notes';

function ticketIdOfPath(path: string): string {
  return ticketIdOfRouteSegment(path.split('/').at(-1) ?? '');
}

function ShareTicketLink({ publicUrl }: { publicUrl: string }) {
  const { t } = useTranslation();
  return (
    <Popover>
      <PopoverTrigger asChild>
        <IconAction icon={Link2} label={t('ticket.shareLink')} />
      </PopoverTrigger>
        <PopoverContent className="p-3 w-96 max-w-[calc(100vw-2rem)]">
          <div className="space-y-2">
            <p className="text-xs text-muted-foreground">{t('ticket.shareLinkDesc')}</p>
            <CopyField
              id="ticket-public-link"
              fieldLabel={t('ticket.publicLinkLabel')}
              value={publicUrl}
              label={t('ticket.copyLink')}
              failureMessage={t('ticket.copyLinkFailed')}
            />
          </div>
        </PopoverContent>
    </Popover>
  );
}

function TicketLoadingSkeleton() {
  return (
    <div className="space-y-6 py-4">
      <div className="flex items-center gap-3">
        <Skeleton className="h-8 w-8 rounded" />
        <Skeleton className="h-6 w-64" />
        <Skeleton className="h-5 w-16 ml-auto" />
      </div>
      <div className="space-y-4">
        <div className="flex items-center gap-3">
          <Skeleton className="h-10 w-10 rounded-full" />
          <div className="space-y-1">
            <Skeleton className="h-4 w-32" />
            <Skeleton className="h-3 w-20" />
          </div>
        </div>
        <Skeleton className="h-20 w-full" />
        <Skeleton className="h-20 w-full" />
        <Skeleton className="h-20 w-3/4" />
      </div>
    </div>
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

function TicketConversation({ ticket }: { ticket: PanelTicket }) {
  const { canListStaff, userPermissions } = usePermissions();
  const { data: staffListing } = useStaff({ enabled: canListStaff });
  const messageListRef = useRef<HTMLDivElement>(null);
  const category = ticketCategoryOf(ticket);
  const messages = useMemo(() => ticketMessagesOf(ticket), [ticket]);
  const messageCount = messages.length;
  const reopen = useTicketReopen(ticket.id);
  const reply = useTicketReply(ticket);
  const quickActions = useQuickActions(category);
  const { canReply, canReopen } = ticketConversationAccess(userPermissions);
  const mayPunish = userPermissions.some((permission) => permission.startsWith(PUNISHMENT_APPLY_PREFIX));
  const showsComposer = canReply || (mayPunish && offersPunishment(quickActions, category));

  const seenMessageCountRef = useRef(messageCount);

  useEffect(() => {
    const list = messageListRef.current;
    const grew = messageCount > seenMessageCountRef.current;
    seenMessageCountRef.current = messageCount;
    if (grew && list !== null) list.scrollTop = list.scrollHeight;
  }, [messageCount]);

  return (
    <div className="space-y-4">
      <div ref={messageListRef} className="max-h-[480px] overflow-y-auto divide-y">
        {keyByContent(messages, messageIdentityKey).map(({ key, item }) => (
          <TicketMessageItem
            key={key}
            message={item}
            creatorUuid={ticket.creatorUuid}
            staff={staffListing?.staff}
          />
        ))}
      </div>

      {ticket.locked && <TicketReopenForm reopen={reopen} canReopen={canReopen} />}
      {!ticket.locked && showsComposer && (
        <TicketReplyComposer ticket={ticket} category={category} quickActions={quickActions} canReply={canReply} reply={reply} />
      )}
    </div>
  );
}

function TicketWorkspace({ ticket }: { ticket: PanelTicket }) {
  const { t } = useTranslation();
  const { canReadPunishmentTypes, userPermissions } = usePermissions();
  const { data: punishmentTypes = [] } = usePunishmentTypes({ enabled: canReadPunishmentTypes });
  const [activeTab, setActiveTab] = useState<TicketTab>('conversation');
  const noteAccess = ticketNoteAccess(userPermissions);
  const showsNotes = noteAccess.canView || noteAccess.canAdd;
  const category = ticketCategoryOf(ticket);

  return (
    <>
      <TicketSummaryCard ticket={ticket} category={category} />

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

      {showsNotes ? (
        <Tabs value={activeTab} onValueChange={(value) => { if (value === 'conversation' || value === 'notes') setActiveTab(value); }} className="space-y-4">
          <TabsList>
            <TabsTrigger value="conversation">{t('ticket.tabs.conversation')}</TabsTrigger>
            <TabsTrigger value="notes">{t('ticket.tabs.notes')}</TabsTrigger>
          </TabsList>
          <TabsContent value="conversation" forceMount hidden={activeTab !== 'conversation'} className="mt-0">
            <TicketConversation ticket={ticket} />
          </TabsContent>
          <TabsContent value="notes" forceMount hidden={activeTab !== 'notes'} className="mt-0">
            <TicketNotesPanel ticketId={ticket.id} notes={ticket.notes} canView={noteAccess.canView} canAdd={noteAccess.canAdd} />
          </TabsContent>
        </Tabs>
      ) : (
        <TicketConversation ticket={ticket} />
      )}
    </>
  );
}

function TicketDetail() {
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
    setLocation(TICKETS_PAGE_PATH);
  };

  useEffect(() => {
    if (loadedTicketId) {
      void invalidateQueryKeys(queryClient, TICKET_UPDATES_QUERY_ROOTS);
    }
  }, [loadedTicketId]);

  return (
    <TooltipProvider>
      <PageContainer>
        <div className="flex flex-col space-y-4">
          <div className="flex items-center justify-between w-full">
            <Button variant="ghost" size="sm" className="gap-1" onClick={backToTickets}>
              <ArrowLeft className="h-4 w-4" />
              {t('ticket.backToTickets')}
            </Button>
            {ticket?.publicUrl && <ShareTicketLink publicUrl={ticket.publicUrl} />}
          </div>

          {isLoading && <TicketLoadingSkeleton />}

          {isLoadingError && (
            <TicketProblem
              title={t('ticket.loadFailed')}
              description={t('ticket.loadFailedDesc')}
              actionLabel={t('common.tryAgain')}
              onAction={() => {
                void refetch();
              }}
            />
          )}

          {ticket === null && (
            <TicketProblem
              title={t('ticket.notFound')}
              description={t('ticket.notFoundDesc', { id: ticketId })}
              actionLabel={t('ticket.backToTickets')}
              onAction={backToTickets}
            />
          )}

          {ticket && <TicketWorkspace key={ticket.id} ticket={ticket} />}
        </div>
      </PageContainer>
    </TooltipProvider>
  );
}

const TicketDetailPage = () => <PageSlide depthOf={ticketsDepth}><TicketDetail /></PageSlide>;

export default TicketDetailPage;
