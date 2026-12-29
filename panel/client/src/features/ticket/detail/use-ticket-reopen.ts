import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/app/session/use-auth';
import { useUpdateTicket } from '@/features/ticket/tickets';
import { toastFailure } from '@/api/failure-toast';
import { refusalText } from '@/api/refusal-messages';
import { REOPEN_ACTION } from '../messages/quick-actions';

export interface TicketReopen {
  text: string;
  setText: (text: string) => void;
  reopen: () => void;
  isReopening: boolean;
}

export function useTicketReopen(ticketId: string): TicketReopen {
  const { t } = useTranslation();
  const { user } = useAuth();
  const updateTicket = useUpdateTicket();
  const [text, setText] = useState('');

  const reopen = () => {
    const sent = text;
    updateTicket.mutateAsync({
      id: ticketId,
      author: user?.username ?? '',
      data: {
        locked: false,
        status: 'Open',
        newReply: {
          content: sent || t('ticket.reopen.defaultMessage'),
          action: REOPEN_ACTION,
        },
      },
    }).then(
      () => {
        setText((current) => (current === sent ? '' : current));
      },
      (error: unknown) => {
        toastFailure(error, { title: t('toast.error'), description: refusalText(error, t, t('ticket.reopen.failed')) });
      },
    );
  };

  return { text, setText, reopen, isReopening: updateTicket.isPending };
}
