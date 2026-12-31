import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Section } from '@/components/ui/Section';
import { keyByContent } from '@/lib/stable-keys';
import type { PanelTicketChatLine } from '@/features/ticket/tickets';
import { formatTime } from '@/lib/time/date-utils';

const RECENT_LINES = 6;

function chatLineContentKey(line: PanelTicketChatLine): string {
  return `${String(line.timestamp ?? '')}|${line.sender}|${line.text}`;
}

function ChatLine({ line }: { line: PanelTicketChatLine }) {
  const structured = line.sender !== '';
  const timeLabel = structured && line.timestamp !== null ? formatTime(line.timestamp) : '';

  return (
    <div className="flex gap-2 py-0.5">
      {timeLabel ? <span className="shrink-0 text-muted-foreground">{timeLabel}</span> : null}
      {structured ? <span className="font-semibold text-primary">{line.sender}:</span> : null}
      <span className="min-w-0 text-foreground wrap-anywhere">{line.text}</span>
    </div>
  );
}

export function TicketChatLog({ lines }: { lines: readonly PanelTicketChatLine[] }) {
  const { t } = useTranslation();
  const [showsAll, setShowsAll] = useState(false);
  const keyedLines = keyByContent(lines, chatLineContentKey);
  const visibleLines = showsAll ? keyedLines : keyedLines.slice(-RECENT_LINES);

  return (
    <Section
      title={t('ticket.chatLog.title', { count: lines.length })}
      className="space-y-2"
      action={lines.length > RECENT_LINES && (
        <Button variant="ghost" size="sm" className="-mr-3 h-7 text-muted-foreground" aria-expanded={showsAll} onClick={() => { setShowsAll(!showsAll); }}>
          {t(showsAll ? 'common.showLess' : 'common.showMore')}
        </Button>
      )}
    >
      <div className="rounded-md bg-field p-3 font-mono text-sm">
        {visibleLines.map(({ key, item }) => <ChatLine key={key} line={item} />)}
      </div>
    </Section>
  );
}
