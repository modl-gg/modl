import { RenameStaffRequestSchema } from '@proto/modl/v1/staff_panel_pb.ts';
import { maxLengthOf } from '@/api/proto-bounds.ts';

export const DISPLAY_NAME_MAX_LENGTH = maxLengthOf(RenameStaffRequestSchema.field.username);

const WRITTEN_NAME = /^(?:\p{L}\p{M}*|[\p{Nd}_.-])+(?: (?:\p{L}\p{M}*|[\p{Nd}_.-])+)*$/u;
const INVISIBLE = /\p{Default_Ignorable_Code_Point}/u;
const LINK = /[\p{L}\p{M}\p{Nd}]\.\p{L}{2,}/u;
const LATIN = /\p{Script=Latin}/u;
const LATIN_LOOKALIKE = /[\p{Script=Cyrillic}\p{Script=Greek}]/u;

function mixesLookalikeAlphabets(name: string): boolean {
  return name.split(' ').some((word) => LATIN.test(word) && LATIN_LOOKALIKE.test(word));
}

export function storedDisplayName(typed: string): string {
  return typed.trim().normalize('NFC');
}

export function isValidDisplayName(typed: string): boolean {
  const name = storedDisplayName(typed);
  return WRITTEN_NAME.test(name)
    && !INVISIBLE.test(name)
    && !LINK.test(name)
    && !mixesLookalikeAlphabets(name)
    && Array.from(name).length <= DISPLAY_NAME_MAX_LENGTH;
}
