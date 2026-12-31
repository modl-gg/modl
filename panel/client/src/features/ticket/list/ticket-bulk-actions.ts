import { TicketAssigneesSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { PERMISSIONS } from '@/app/session/permissions.ts';
import { maxItemsOf } from '@/api/proto-bounds.ts';
import type { PermissionCheck } from '@/features/punishment/punishment-actions.ts';

export const MAX_TICKET_ASSIGNEES = maxItemsOf(TicketAssigneesSchema.field.names);

export interface BulkTicketActions {
  readonly changeStatus: boolean;
  readonly label: boolean;
  readonly assign: boolean;
}

export function bulkTicketActions(has: PermissionCheck): BulkTicketActions {
  const mayBulkUpdate = has(PERMISSIONS.TICKET_CLOSE_ALL);
  return {
    changeStatus: mayBulkUpdate,
    label: mayBulkUpdate && has(PERMISSIONS.TICKET_MANAGE_TAGS),
    assign: mayBulkUpdate && has(PERMISSIONS.TICKET_REPLY_ALL),
  };
}
