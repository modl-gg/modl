import { isRecord } from '../format/guards.ts';
import { type ReplayRefusal, isReplayRefusal } from '../format/ReplayRefusals.ts';
import { type PreparedReplay, parsePreparedReplay } from './PreparedReplay.ts';

export interface PreparationRequest {
  readonly buffer: ArrayBuffer;
}

export type PreparationResponse =
  | { readonly type: 'prepared'; readonly replay: PreparedReplay }
  | { readonly type: 'refused'; readonly refusal: ReplayRefusal }
  | { readonly type: 'failure'; readonly message: string };

export function parsePreparationRequest(value: unknown): PreparationRequest | null {
  return isRecord(value) && value['buffer'] instanceof ArrayBuffer ? { buffer: value['buffer'] } : null;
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
