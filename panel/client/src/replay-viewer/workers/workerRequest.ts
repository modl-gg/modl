export type WorkerFailure = 'aborted' | 'crashed' | 'undeliverable' | 'unexpected';

export interface WorkerEndpoint {
  addEventListener(type: 'message' | 'messageerror' | 'error', listener: (event: Event) => void): void;
  terminate(): void;
}

export interface WorkerReply<R> {
  resolve(value: R): void;
  reject(error: Error): void;
}

export interface WorkerRequest<E extends WorkerEndpoint, M, R> {
  readonly start: () => E;
  readonly signal: AbortSignal;
  readonly send: (worker: E) => void;
  readonly parse: (data: unknown) => M | null;
  readonly receive: (message: M, reply: WorkerReply<R>) => void;
  readonly failure: (reason: WorkerFailure) => Error;
}

export async function requestFromWorker<E extends WorkerEndpoint, M, R>(request: WorkerRequest<E, M, R>): Promise<R> {
  return new Promise<R>((resolve, reject) => {
    if (request.signal.aborted) {
      reject(request.failure('aborted'));
      return;
    }
    const worker = request.start();
    let settled = false;
    const settle = (complete: () => void): void => {
      if (settled) return;
      settled = true;
      request.signal.removeEventListener('abort', abort);
      worker.terminate();
      complete();
    };
    const reply: WorkerReply<R> = {
      resolve: (value) => { settle(() => { resolve(value); }); },
      reject: (error) => { settle(() => { reject(error); }); },
    };
    const abort = (): void => { reply.reject(request.failure('aborted')); };
    request.signal.addEventListener('abort', abort, { once: true });
    worker.addEventListener('error', () => { reply.reject(request.failure('crashed')); });
    worker.addEventListener('messageerror', () => { reply.reject(request.failure('undeliverable')); });
    worker.addEventListener('message', (event) => {
      if (settled) return;
      try {
        const message = event instanceof MessageEvent ? request.parse(event.data) : null;
        if (message === null) reply.reject(request.failure('unexpected'));
        else request.receive(message, reply);
      } catch {
        reply.reject(request.failure('unexpected'));
      }
    });
    request.send(worker);
  });
}
