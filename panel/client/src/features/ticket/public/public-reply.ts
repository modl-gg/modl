import { AddReplyRequestSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { maxLengthOf } from '@/api/proto-bounds.ts';

export const MAX_PUBLIC_REPLY_CHARACTERS = maxLengthOf(AddReplyRequestSchema.field.content);
