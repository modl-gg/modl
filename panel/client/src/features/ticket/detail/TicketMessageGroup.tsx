import { memo, useEffect, useRef, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Badge } from '@/components/ui/Badge';
import MarkdownRenderer from '@/features/markdown/MarkdownRenderer';
import { keyByContent } from '@/lib/stable-keys';
import type { StaffMember } from '@/features/settings/staff/members/staff';
import { cn } from '@/lib/utils';
import { formatDate, formatTime } from '@/lib/time/date-utils';
import { ActionBadge } from '../messages/ActionBadge';
import type { MessageGroup } from '../messages/message-groups';
import { MessageHeader } from '../messages/MessageHeader';
import { isNamedSender, messageSenderName } from '../messages/message-preview';
import { TicketAttachmentList } from '../messages/TicketAttachmentList';
import { TicketMessageAvatar } from '../messages/TicketMessageAvatar';
import { MessageMenu } from './MessageMenu';
import { isStaffMessage, messageIdentityKey, type TicketMessageView } from '../ticket-view';

const MESSAGE_ROW_CLASSES = 'group/message relative -mx-3 flex gap-3 px-3 py-0.5 hover:bg-field has-data-[state=open]:bg-field lg:-mx-5 lg:px-5';

interface MessageContext {
  ticketId: string;
  linkedId: string | undefined;
  onQuote: ((text: string) => void) | undefined;
}

interface TicketMessageGroupProps extends MessageContext {
  group: MessageGroup<TicketMessageView>;
  creatorUuid: string;
  staff: readonly StaffMember[] | undefined;
}

function MessageBodyView({ message }: { message: TicketMessageView }) {
  return (
    <div className={cn('text-sm', message.isPending && 'opacity-50')}>
      {message.content !== '' && <MarkdownRenderer content={message.content} />}
      <TicketAttachmentList attachments={message.attachments} />
    </div>
  );
}

const MessageBody = memo(MessageBodyView);

interface MessageRowProps extends MessageContext {
  message: TicketMessageView;
  className: string;
  children: ReactNode;
}

function MessageRow({ message, ticketId, linkedId, onQuote, className, children }: MessageRowProps) {
  const rowRef = useRef<HTMLDivElement>(null);
  const isLinked = message.id !== '' && message.id === linkedId;

  useEffect(() => {
    if (isLinked) rowRef.current?.scrollIntoView({ block: 'center' });
  }, [isLinked]);

  return (
    <div ref={rowRef} className={cn(MESSAGE_ROW_CLASSES, isLinked && 'bg-primary/15', className)}>
      {children}
      {!message.isPending && <MessageMenu ticketId={ticketId} message={message} onQuote={onQuote} />}
    </div>
  );
}

function FollowingMessage({ message, ...context }: MessageContext & { message: TicketMessageView }) {
  return (
    <MessageRow {...context} message={message} className="items-center">
      <span className="flex w-8 shrink-0 justify-end">
        {message.created > 0 && (
          <span className="inline-block -translate-y-[0.5px] whitespace-nowrap text-[10px] text-muted-foreground opacity-0 group-hover/message:opacity-100">
            {formatTime(message.created)}
          </span>
        )}
      </span>
      <div className="min-w-0 flex-1 pr-7">
        <MessageBody message={message} />
      </div>
    </MessageRow>
  );
}

export function TicketMessageGroup({ group: { first, following }, creatorUuid, staff, ...context }: TicketMessageGroupProps) {
  const { t } = useTranslation();
  const isNamed = isNamedSender(first);

  return (
    <div>
      <MessageRow {...context} message={first} className="items-start pt-1">
        <TicketMessageAvatar message={first} creatorUuid={creatorUuid} staff={staff} />
        <div className="min-w-0 flex-1 pr-7">
          <MessageHeader sender={messageSenderName(first, t)} date={first.created > 0 ? formatDate(new Date(first.created).toISOString()) : null}>
            {isNamed && isStaffMessage(first) && (
              <Badge>{t('playerTicket.staffBadge')}</Badge>
            )}
            {isNamed && first.senderType === 'system' && (
              <Badge variant="outline">{t('playerTicket.systemBadge')}</Badge>
            )}
            {first.closedAs !== undefined && <ActionBadge action={first.closedAs} />}
          </MessageHeader>
          <MessageBody message={first} />
        </div>
      </MessageRow>
      {keyByContent(following, messageIdentityKey).map(({ key, item }) => <FollowingMessage key={key} message={item} {...context} />)}
    </div>
  );
}
