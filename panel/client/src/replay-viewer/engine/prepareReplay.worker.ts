import { ReplayFormatError } from '../format/ReplayModel.ts';
import { preparedTransfers } from './PreparedReplay.ts';
import { type PreparationRequest, type PreparationResponse, parsePreparationRequest } from './preparationProtocol.ts';
import { prepareReplayData } from './prepareReplay.ts';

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
