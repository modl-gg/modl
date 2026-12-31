import { PatchAppealSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { inclusiveRangeOf } from '@/api/proto-bounds.ts';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number.ts';

const UNLIMITED = 0;
const DEFAULT_LIMIT = '1';

export const APPEAL_LIMIT_RANGE: WholeNumberRange = {
  min: 1,
  max: inclusiveRangeOf(PatchAppealSettingsRequestSchema.field.appealsPerPunishment).max,
};

export interface AppealLimitDraft {
  unlimited: boolean;
  limit: string;
}

export function appealLimitDraft(stored: number): AppealLimitDraft {
  const unlimited = stored === UNLIMITED;
  return { unlimited, limit: unlimited ? DEFAULT_LIMIT : String(stored) };
}

export function appealsPerPunishment({ unlimited, limit }: AppealLimitDraft): number | null {
  return unlimited ? UNLIMITED : wholeNumberInRange(limit, APPEAL_LIMIT_RANGE);
}
