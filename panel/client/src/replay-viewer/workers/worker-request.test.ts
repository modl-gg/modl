import test from 'node:test';
import assert from 'node:assert/strict';
import { type WorkerEndpoint, type WorkerFailure, type WorkerReply, requestFromWorker } from './worker-request.ts';

class FakeWorker extends EventTarget implements WorkerEndpoint {
  terminated = false;
  sent = 0;

  terminate(): void {
    this.terminated = true;
  }

  reply(data: unknown): void {
    this.dispatchEvent(new MessageEvent('message', { data }));
  }
}

class Failure extends Error {
  readonly reason: WorkerFailure;

  constructor(reason: WorkerFailure) {
    super(reason);
    this.reason = reason;
  }
}

function parseCount(data: unknown): { readonly count: number; readonly done: boolean } | null {
  if (typeof data !== 'object' || data === null || !('count' in data) || typeof data.count !== 'number') return null;
  return { count: data.count, done: 'done' in data && data.done === true };
}

type CountMessage = NonNullable<ReturnType<typeof parseCount>>;

type CountReceiver = (message: CountMessage, reply: WorkerReply<number>) => void;

async function run(worker: FakeWorker, signal: AbortSignal, progress: number[]): Promise<number> {
  return runWith(worker, signal, (message, reply) => {
    if (message.done) reply.resolve(message.count);
    else progress.push(message.count);
  });
}

async function runWith(worker: FakeWorker, signal: AbortSignal, receive: CountReceiver): Promise<number> {
  return requestFromWorker({
    start: () => worker,
    signal,
    send: (target) => { target.sent += 1; },
    parse: parseCount,
    receive,
    failure: (reason) => new Failure(reason),
  });
}

async function failureOf(promise: Promise<number>): Promise<WorkerFailure | null> {
  try {
    await promise;
    return null;
  } catch (error) {
    return error instanceof Failure ? error.reason : null;
  }
}

await test('progress messages keep the request open until it settles', async () => {
  const worker = new FakeWorker();
  const progress: number[] = [];
  const result = run(worker, new AbortController().signal, progress);
  worker.reply({ count: 1 });
  worker.reply({ count: 2, done: true });
  worker.reply({ count: 3, done: true });
  assert.equal(await result, 2);
  assert.deepEqual(progress, [1]);
  assert.equal(worker.sent, 1);
  assert.ok(worker.terminated);
});

await test('a message that does not parse fails the request', async () => {
  const worker = new FakeWorker();
  const result = run(worker, new AbortController().signal, []);
  worker.reply('garbage');
  assert.equal(await failureOf(result), 'unexpected');
  assert.ok(worker.terminated);
});

await test('a receiver that throws fails the request and terminates the worker', async () => {
  const worker = new FakeWorker();
  const result = runWith(worker, new AbortController().signal, () => { throw new RangeError('out of bounds'); });
  worker.reply({ count: 1 });
  assert.equal(await failureOf(result), 'unexpected');
  assert.ok(worker.terminated);
});

await test('a message that cannot be deserialized fails the request', async () => {
  const worker = new FakeWorker();
  const result = run(worker, new AbortController().signal, []);
  worker.dispatchEvent(new Event('messageerror'));
  assert.equal(await failureOf(result), 'undeliverable');
  assert.ok(worker.terminated);
});

await test('a worker error fails the request', async () => {
  const worker = new FakeWorker();
  const result = run(worker, new AbortController().signal, []);
  worker.dispatchEvent(new Event('error'));
  assert.equal(await failureOf(result), 'crashed');
});

await test('aborting terminates the worker and an aborted signal never starts one', async () => {
  const worker = new FakeWorker();
  const controller = new AbortController();
  const result = run(worker, controller.signal, []);
  controller.abort();
  assert.equal(await failureOf(result), 'aborted');
  assert.ok(worker.terminated);

  const unused = new FakeWorker();
  assert.equal(await failureOf(run(unused, controller.signal, [])), 'aborted');
  assert.equal(unused.sent, 0);
});
