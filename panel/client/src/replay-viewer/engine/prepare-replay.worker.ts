import { ReplayFormatError } from '../format/replay-model.ts';
import { preparedTransfers } from './prepared-replay.ts';
import { type PreparationRequest, type PreparationResponse, parsePreparationRequest } from './preparation-protocol.ts';
import { prepareReplayData } from './prepare-replay.ts';

function send(message: PreparationResponse, transfer: Transferable[] = []): void {
  postMessage(message, { transfer });
}

async function prepare(request: PreparationRequest): Promise<void> {
  try {
    const replay = await prepareReplayData(request.buffer, request.formatVersion);
    send({ type: 'prepared', replay }, preparedTransfers(replay));
  } catch (error) {
    if (error instanceof ReplayFormatError) send({ type: 'refused', refusal: error.refusal });
    else send({ type: 'failure', message: error instanceof Error ? error.message : 'replay preparation failed' });
  }
}

addEventListener('message', (event: MessageEvent<unknown>) => {
  const request = parsePreparationRequest(event.data);
  if (request !== null) void prepare(request);
});
