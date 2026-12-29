import { useQuickResponses } from '@/features/ticket/ticket-settings';
import { usePermissions } from '@/app/session/use-permissions';
import { showsAppealDecision } from '@/features/punishment/punishment-actions';
import type { TicketCategory } from '@/features/ticket/ticket-categories';
import { quickActionsFor, type QuickActionEntry } from '../messages/quick-actions';

export function useQuickActions(category: TicketCategory): readonly QuickActionEntry[] {
  const { hasPermission, canCloseTickets } = usePermissions();
  const { data: quickResponses } = useQuickResponses();
  return quickActionsFor(
    quickResponses?.data,
    category,
    (decision) => showsAppealDecision(hasPermission, decision),
    canCloseTickets,
  );
}
