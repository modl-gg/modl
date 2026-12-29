import { ReplayFormatError } from '../format/replay-model.ts';
import type { PreparedReplay } from './prepared-replay.ts';
import { type PreparationRequest, type PreparationResponse, parsePreparationResponse } from './preparation-protocol.ts';
import { type WorkerFailure, type WorkerReply, requestFromWorker } from '../workers/worker-request.ts';

export class ReplayPreparationError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'ReplayPreparationError';
  }
}

function settle(response: PreparationResponse, reply: WorkerReply<PreparedReplay>): void {
  switch (response.type) {
    case 'prepared':
      reply.resolve(response.replay);
      return;
    case 'refused':
      reply.reject(new ReplayFormatError(response.refusal));
      return;
    case 'failure':
      reply.reject(new ReplayPreparationError(response.message));
  }
}

function preparationFailure(reason: WorkerFailure): Error {
  switch (reason) {
    case 'aborted':
      return new DOMException('aborted', 'AbortError');
    case 'crashed':
      return new ReplayPreparationError('replay preparation worker failed');
    case 'undeliverable':
      return new ReplayPreparationError('replay preparation message failed');
    case 'unexpected':
      return new ReplayPreparationError('unexpected replay preparation message');
  }
}

function startWorker(): Worker {
  return new Worker(new URL('./prepare-replay.worker.ts', import.meta.url), { type: 'module', name: 'modl-replay-prepare' });
}

export async function loadPreparedReplay(buffer: ArrayBuffer, formatVersion: number | null, signal: AbortSignal): Promise<PreparedReplay> {
  const request: PreparationRequest = { buffer, formatVersion };
  return requestFromWorker({
    start: startWorker,
    signal,
    send: (worker) => { worker.postMessage(request, [buffer]); },
    parse: parsePreparationResponse,
    receive: settle,
    failure: preparationFailure,
  });
}
