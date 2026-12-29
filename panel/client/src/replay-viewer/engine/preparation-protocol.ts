import { isRecord } from '../format/guards.ts';
import { type ReplayRefusal, isReplayRefusal } from '../format/replay-refusals.ts';
import { type PreparedReplay, parsePreparedReplay } from './prepared-replay.ts';

export interface PreparationRequest {
  readonly buffer: ArrayBuffer;
  readonly formatVersion: number | null;
}

export type PreparationResponse =
  | { readonly type: 'prepared'; readonly replay: PreparedReplay }
  | { readonly type: 'refused'; readonly refusal: ReplayRefusal }
  | { readonly type: 'failure'; readonly message: string };

function isFormatVersion(value: unknown): value is number | null {
  return value === null || (typeof value === 'number' && Number.isInteger(value));
}

export function parsePreparationRequest(value: unknown): PreparationRequest | null {
  if (!isRecord(value)) return null;
  const { buffer, formatVersion } = value;
  return buffer instanceof ArrayBuffer && isFormatVersion(formatVersion) ? { buffer, formatVersion } : null;
}

export function parsePreparationResponse(value: unknown): PreparationResponse | null {
  if (!isRecord(value)) return null;
  switch (value['type']) {
    case 'prepared': {
      const replay = parsePreparedReplay(value['replay']);
      return replay === null ? null : { type: 'prepared', replay };
    }
    case 'refused': {
      const { refusal } = value;
      return isReplayRefusal(refusal) ? { type: 'refused', refusal } : null;
    }
    case 'failure': {
      const { message } = value;
      return typeof message === 'string' ? { type: 'failure', message } : null;
    }
    default:
      return null;
  }
}
