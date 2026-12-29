import { PanelUpdateProfileRequestSchema } from '@proto/modl/v1/auth_pb.ts';
import { maxLengthOf } from '@/api/proto-bounds.ts';

export const DISPLAY_NAME_MAX_LENGTH = maxLengthOf(PanelUpdateProfileRequestSchema.field.username);

export function isValidDisplayName(name: string): boolean {
  const trimmed = name.trim();
  return trimmed !== '' && Array.from(trimmed).length <= DISPLAY_NAME_MAX_LENGTH;
}
