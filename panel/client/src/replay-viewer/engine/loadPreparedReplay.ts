import { ReplayFormatError } from '../format/ReplayModel.ts';
import type { PreparedReplay } from './PreparedReplay.ts';
import { type PreparationRequest, type PreparationResponse, parsePreparationResponse } from './preparationProtocol.ts';

export class ReplayPreparationError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'ReplayPreparationError';
  }
}

function settle(response: PreparationResponse, resolve: (replay: PreparedReplay) => void, reject: (error: Error) => void): void {
  switch (response.type) {
    case 'prepared':
      resolve(response.replay);
      return;
    case 'refused':
      reject(new ReplayFormatError(response.refusal));
      return;
    case 'failure':
      reject(new ReplayPreparationError(response.message));
  }
}

export async function loadPreparedReplay(buffer: ArrayBuffer, formatVersion: number | null, signal: AbortSignal): Promise<PreparedReplay> {
  signal.throwIfAborted();
  const worker = new Worker(new URL('./prepareReplay.worker.ts', import.meta.url), { type: 'module', name: 'modl-replay-prepare' });
  return new Promise<PreparedReplay>((resolve, reject) => {
    const finish = (): void => {
      signal.removeEventListener('abort', abort);
      worker.terminate();
    };
    const abort = (): void => {
      finish();
      reject(new DOMException('aborted', 'AbortError'));
    };
    signal.addEventListener('abort', abort, { once: true });
    worker.addEventListener('error', () => {
      finish();
      reject(new ReplayPreparationError('replay preparation worker failed'));
    });
    worker.addEventListener('messageerror', () => {
      finish();
      reject(new ReplayPreparationError('replay preparation message failed'));
    });
    worker.addEventListener('message', (event: MessageEvent<unknown>) => {
      finish();
      const response = parsePreparationResponse(event.data);
      if (response === null) reject(new ReplayPreparationError('unexpected replay preparation message'));
      else settle(response, resolve, reject);
    });
    const request: PreparationRequest = { buffer, formatVersion };
    worker.postMessage(request, [buffer]);
  });
}
