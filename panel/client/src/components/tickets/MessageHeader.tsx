import type { ReactNode } from 'react';

interface MessageHeaderProps {
  sender: string;
  date: string | null;
  children?: ReactNode;
}

export function MessageHeader({ sender, date, children }: MessageHeaderProps) {
  return (
    <div className="mb-1 flex flex-wrap items-center gap-x-2 gap-y-1">
      <span className="min-w-0 wrap-anywhere text-sm font-medium">{sender}</span>
      {date !== null && <span className="whitespace-nowrap text-xs text-muted-foreground">{date}</span>}
      {children}
    </div>
  );
}
