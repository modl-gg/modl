import type { MouseEvent, ReactNode } from 'react';
import { useLeavePrompt } from '@/features/attachment/use-leave-prompt';
import { absoluteWebHref } from '@/lib/utils';

export function ExternalLink({ href, children }: { href: string | undefined; children: ReactNode }): ReactNode {
  const { askToLeave, dialog } = useLeavePrompt();
  const address = absoluteWebHref(href);
  if (address === undefined) return children;

  const askFirst = (event: MouseEvent) => {
    event.preventDefault();
    void askToLeave(address);
  };

  return (
    <>
      <a
        href={address}
        target="_blank"
        rel="noopener noreferrer"
        onClick={askFirst}
        onAuxClick={(event) => {
          if (event.button === 1) askFirst(event);
        }}
      >
        {children}
      </a>
      {dialog}
    </>
  );
}
