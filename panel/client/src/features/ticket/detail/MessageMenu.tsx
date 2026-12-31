import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Ellipsis } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/DropdownMenu';
import { useCopyToClipboard } from '@/components/ui/use-copy-to-clipboard';
import { toast } from '@/components/ui/use-toast';
import { messageLink } from '../messages/message-actions';
import type { TicketMessageView } from '../ticket-view';

interface MessageMenuProps {
  ticketId: string;
  message: TicketMessageView;
  onQuote: ((text: string) => void) | undefined;
}

export function MessageMenu({ ticketId, message, onQuote }: MessageMenuProps) {
  const { t } = useTranslation();
  const { copy } = useCopyToClipboard(t('ticket.message.copyFailed'));
  const quotedRef = useRef(false);

  const copyAndTell = async (text: string) => {
    if (await copy(text)) toast({ title: t('common.copied') });
  };

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          aria-label={t('ticket.message.menu')}
          className="absolute inset-y-0 right-2 my-auto h-7 w-7 text-foreground hover:bg-transparent focus-visible:opacity-100 data-[state=open]:opacity-100 lg:right-4 [@media(hover:hover)]:opacity-0 [@media(hover:hover)]:group-hover/message:opacity-100"
        >
          <Ellipsis className="h-4 w-4" aria-hidden="true" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent
        align="end"
        onCloseAutoFocus={(event) => {
          if (!quotedRef.current) return;
          quotedRef.current = false;
          event.preventDefault();
          onQuote?.(message.content);
        }}
      >
        {onQuote !== undefined && message.content.trim() !== '' && (
          <DropdownMenuItem onSelect={() => { quotedRef.current = true; }}>{t('ticket.message.quote')}</DropdownMenuItem>
        )}
        {message.content.trim() !== '' && (
          <DropdownMenuItem onSelect={() => { void copyAndTell(message.content); }}>{t('ticket.message.copyText')}</DropdownMenuItem>
        )}
        {message.id !== '' && (
          <DropdownMenuItem onSelect={() => { void copyAndTell(messageLink(window.location.origin, ticketId, message.id)); }}>
            {t('ticket.message.copyLink')}
          </DropdownMenuItem>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
