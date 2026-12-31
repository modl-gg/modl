import { useLocation, useSearch } from 'wouter';
import { useViewportNarrowerThan } from '@/lib/browser/use-viewport-narrower-than';
import { isConversationSearch, ticketConversationPath, ticketRoutePath } from '../ticket-view';

const TWO_COLUMNS_FROM_PX = 1024;
const DETAILS_MARKER = 'modlTicketDetails';

export interface ConversationView {
  readonly isSeparatePage: boolean;
  readonly isOpen: boolean;
  readonly open: () => void;
  readonly close: () => void;
}

function openedFromDetails(state: unknown): boolean {
  return typeof state === 'object' && state !== null && DETAILS_MARKER in state;
}

export function useConversationView(ticketId: string): ConversationView {
  const isSeparatePage = useViewportNarrowerThan(TWO_COLUMNS_FROM_PX);
  const search = useSearch();
  const [, setLocation] = useLocation();

  const open = () => {
    setLocation(ticketConversationPath(ticketId), { state: { [DETAILS_MARKER]: true } });
  };

  const close = () => {
    if (openedFromDetails(window.history.state)) window.history.back();
    else setLocation(ticketRoutePath(ticketId), { replace: true });
  };

  return { isSeparatePage, isOpen: isSeparatePage && isConversationSearch(search), open, close };
}
