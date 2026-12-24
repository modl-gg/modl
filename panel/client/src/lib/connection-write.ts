export type ConnectionWrite = 'connection' | 'acknowledgement' | 'none';

export interface ConnectionDraftState {
  connectionChanged: boolean;
  needsAcknowledgement: boolean;
  accepted: boolean;
  connectionExists: boolean;
}

export function connectionWrite(state: ConnectionDraftState): ConnectionWrite {
  if (state.connectionChanged) return 'connection';
  return state.needsAcknowledgement && state.accepted && state.connectionExists ? 'acknowledgement' : 'none';
}
