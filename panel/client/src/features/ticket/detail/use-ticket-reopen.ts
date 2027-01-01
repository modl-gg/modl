import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/app/session/use-auth';
import { useUpdateTicket, type PanelTicket } from '@/features/ticket/tickets';
import { hasVisibleText } from '@/lib/visible-text';
import { randomId } from '@/lib/random-id';
import { toastFailure } from '@/api/failure-toast';
import { refusalText } from '@/api/refusal-messages';
import { REOPEN_ACTION } from '../messages/quick-actions';

export interface TicketReopen {
  text: string;
  setText: (text: string) => void;
  reopen: () => void;
  isReopening: boolean;
}

export function useTicketReopen(ticket: PanelTicket): TicketReopen {
  const { t } = useTranslation();
  const { user } = useAuth();
  const updateTicket = useUpdateTicket();
  const [written, setWritten] = useState('');
  const [unansweredId, setUnansweredId] = useState<string | undefined>();
  const arrived = unansweredId !== undefined && ticket.messages.some(({ id }) => id === unansweredId);
  const text = arrived ? '' : written;

  const setText = (next: string) => {
    if (arrived) setUnansweredId(undefined);
    setWritten(next);
  };

  const reopen = () => {
    const id = unansweredId === undefined || arrived ? randomId() : unansweredId;
    setUnansweredId(id);
    updateTicket.mutateAsync({
      id: ticket.id,
      author: user?.username ?? '',
      data: {
        locked: false,
        status: 'Open',
        newReply: {
          id,
          content: hasVisibleText(text) ? text : t('ticket.reopen.defaultMessage'),
          action: REOPEN_ACTION,
        },
      },
    }).then(
      () => {
        setWritten('');
      },
      (error: unknown) => {
        toastFailure(error, { title: t('toast.error'), description: refusalText(error, t, t('ticket.reopen.failed')) });
      },
    );
  };

  return { text, setText, reopen, isReopening: updateTicket.isPending };
}
