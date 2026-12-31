import type { ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { useTranslation } from 'react-i18next';
import { ArrowLeft } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { StepSlide, type LastStepRef } from '@/components/ui/Slide';
import { TicketStatusBadge } from '@/features/ticket/TicketStatusBadge';
import type { PanelTicket } from '@/features/ticket/tickets';
import { ticketOpenStateOf } from '../ticket-view';

interface ConversationPageProps {
  ticket: PanelTicket;
  step: number;
  lastStepRef: LastStepRef;
  onBack: () => void;
  children: ReactNode;
}

export function ConversationPage({ ticket, step, lastStepRef, onBack, children }: ConversationPageProps) {
  const { t } = useTranslation();
  return createPortal(
    <div className="fixed inset-0 z-40 overflow-hidden bg-background md:bottom-[var(--window-dock-height,0px)] md:left-24">
      <StepSlide step={step} lastStepRef={lastStepRef} className="flex h-full flex-col">
        <header className="flex shrink-0 items-center gap-2 border-b border-border px-2 py-2">
          <Button variant="ghost" size="icon" className="shrink-0" onClick={onBack} aria-label={t('common.back')}>
            <ArrowLeft className="h-5 w-5" aria-hidden="true" />
          </Button>
          <div className="min-w-0 flex-1">
            <h1 className="truncate font-semibold">{ticket.subject || t('ticket.noSubject')}</h1>
            <div className="flex items-center gap-2">
              <span className="truncate font-mono text-xs text-muted-foreground">#{ticket.id}</span>
              <TicketStatusBadge status={ticketOpenStateOf(ticket) === 'Open' ? 'open' : 'closed'} />
            </div>
          </div>
        </header>
        {children}
      </StepSlide>
    </div>,
    document.body,
  );
}
