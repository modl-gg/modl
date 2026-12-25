import assert from "node:assert/strict";
import test from "node:test";
import { setTimeout } from "node:timers/promises";
import { LogStreamError, type LogFollow, type LogSource } from "./log-source";
import { ContainerLogStream } from "./log-stream";
import { ContainerLog } from "./logs";

interface Follower {
  id: string;
  onLine: (raw: string) => void;
  end: () => void;
}

class FakeDocker implements LogSource {
  id: string | null = "first";
  printed: string[] = [];
  identifyFailure: string | null = null;
  readFailure: string | null = null;
  failuresLeft = Number.POSITIVE_INFINITY;
  reads = 0;
  readonly followers: Follower[] = [];

  async containerId(): Promise<string | null> {
    if (this.identifyFailure !== null && this.fails()) return Promise.reject(new LogStreamError(this.identifyFailure));
    return Promise.resolve(this.id);
  }

  async readAll(): Promise<string[]> {
    this.reads += 1;
    if (this.readFailure !== null && this.fails()) return Promise.reject(new LogStreamError(this.readFailure));
    return Promise.resolve([...this.printed]);
  }

  async readLast(): Promise<string[]> {
    return Promise.resolve(this.printed.slice(-1));
  }

  follow(id: string, onLine: (raw: string) => void): LogFollow {
    let end: () => void = () => undefined;
    const ended = new Promise<void>((resolve) => {
      end = resolve;
    });
    for (const raw of this.printed) onLine(raw);
    this.followers.push({ id, onLine, end });
    return { ended, stop: end };
  }

  private fails(): boolean {
    this.failuresLeft -= 1;
    return this.failuresLeft >= 0;
  }

  get follower(): Follower {
    const latest = this.followers.at(-1);
    if (latest === undefined) throw new Error("nothing follows the log");
    return latest;
  }

  deliver(raw: string): void {
    this.printed.push(raw);
    this.follower.onLine(raw);
  }

  async cutConnection(): Promise<void> {
    this.follower.end();
    await Promise.resolve();
  }

  replaceContainer(id: string): void {
    this.id = id;
    this.printed = [];
  }
}

function at(second: number, text: string): string {
  return `2026-12-24T10:00:${String(second).padStart(2, "0")}.000000000Z ${text}`;
}

function texts(stream: ContainerLogStream, from = 0): string[] {
  return stream.between(from, stream.cursor).map((line) => line.text);
}

function streamOf(docker: FakeDocker): ContainerLogStream {
  return new ContainerLogStream("paper", docker, { followerEndMs: 20, retryPauseMs: 1 });
}

await test("a console whose container cannot be looked up fails instead of looking empty", async () => {
  const docker = new FakeDocker();
  docker.identifyFailure = "docker ps ended with exit code 1";
  await assert.rejects(streamOf(docker).attached(), /docker ps ended/);
});

await test("a console that cannot be read fails instead of looking empty, and is readable again afterwards", async () => {
  const docker = new FakeDocker();
  docker.printed = [at(1, "one")];
  docker.readFailure = "docker logs ended with exit code 1";
  const stream = streamOf(docker);
  await assert.rejects(stream.reconciled(), /console of paper could not be read: docker logs ended/);
  docker.readFailure = null;
  assert.equal(await stream.reconciled(), "present");
  assert.deepEqual(texts(stream), ["one"]);
});

await test("a container that was never created is told apart from one that is gone", async () => {
  const docker = new FakeDocker();
  docker.id = null;
  const stream = streamOf(docker);
  assert.equal(await stream.attached(), "not-created");
  docker.id = "first";
  assert.equal(await stream.attached(), "present");
  docker.id = null;
  await assert.rejects(stream.reconciled(), /its container is gone/);
});

await test("lines printed while the connection was cut are added once after a reconnect", async () => {
  const docker = new FakeDocker();
  docker.printed = [at(1, "one")];
  const stream = streamOf(docker);
  await stream.attached();
  docker.deliver(at(2, "two"));
  const scanned = stream.cursor;
  await docker.cutConnection();
  docker.printed.push(at(3, "missed"));
  await stream.attached();
  assert.equal(docker.followers.length, 2);
  assert.deepEqual(texts(stream, scanned), ["missed"]);
  assert.deepEqual(texts(stream), ["one", "two", "missed"]);
});

await test("a line that arrives late with an older time is still behind the last scan", async () => {
  const docker = new FakeDocker();
  const stream = streamOf(docker);
  await stream.attached();
  docker.deliver(at(5, "newest"));
  const scanned = stream.cursor;
  docker.deliver(at(4, "[ERROR]: late"));
  assert.deepEqual(texts(stream, scanned), ["[ERROR]: late"]);
  assert.deepEqual(texts(stream), ["[ERROR]: late", "newest"]);
});

await test("a line the follower never delivered is found by a full read", async () => {
  const docker = new FakeDocker();
  const stream = streamOf(docker);
  await stream.attached();
  docker.printed.push(at(1, "undelivered"));
  assert.deepEqual(texts(stream), []);
  await stream.reconciled();
  assert.deepEqual(texts(stream), ["undelivered"]);
});

await test("equal lines printed twice are kept twice, also over repeated reads", async () => {
  const docker = new FakeDocker();
  docker.printed = [at(1, "same"), at(1, "same")];
  const stream = streamOf(docker);
  await stream.attached();
  await stream.reconciled();
  assert.deepEqual(texts(stream), ["same", "same"]);
});

await test("unscanned lines of a replaced container stay in the scan, and reads of the new one leave them out", async () => {
  const docker = new FakeDocker();
  docker.printed = [at(1, "old start")];
  const stream = streamOf(docker);
  await stream.attached();
  const scanned = stream.cursor;
  docker.deliver(at(2, "[ERROR]: while stopping"));
  docker.replaceContainer("second");
  docker.follower.end();
  docker.printed = [at(9, "new start")];
  await stream.reconciled();
  assert.deepEqual(texts(stream, scanned), ["[ERROR]: while stopping", "new start"]);
  assert.deepEqual(stream.since(null).map((line) => line.text), ["new start"]);
  assert.equal(docker.follower.id, "second");
});

await test("a replaced container whose log never ends fails the read", async () => {
  const docker = new FakeDocker();
  const stream = streamOf(docker);
  await stream.attached();
  docker.replaceContainer("second");
  await assert.rejects(stream.reconciled(), /log of its replaced container did not end/);
  docker.printed = [at(9, "new start")];
  assert.equal(await stream.reconciled(), "present");
  assert.deepEqual(texts(stream), ["new start"]);
  assert.equal(docker.follower.id, "second");
});

await test("a read or a lookup that fails for a moment is tried again", async () => {
  for (const failure of ["identifyFailure", "readFailure"] as const) {
    const docker = new FakeDocker();
    docker.printed = [at(1, "one")];
    docker[failure] = "docker was busy";
    docker.failuresLeft = 2;
    const stream = streamOf(docker);
    assert.equal(await stream.attached(), "present", failure);
    assert.deepEqual(texts(stream), ["one"], failure);
  }
});

await test("a read that keeps failing is given up after three attempts", async () => {
  const docker = new FakeDocker();
  docker.readFailure = "docker logs failed";
  await assert.rejects(streamOf(docker).attached(), /docker logs failed/);
  assert.equal(docker.reads, 3);
});

function logOf(docker: FakeDocker): ContainerLog {
  const stream = streamOf(docker);
  return new ContainerLog("paper", "paper", { streamOf: () => stream, fullReadMs: 20 });
}

await test("a wait finds a line that a silent follower never delivers", async () => {
  const docker = new FakeDocker();
  const log = logOf(docker);
  const found = log.waitFor(/Done/, { timeoutMs: 10_000 });
  await setTimeout(5);
  docker.printed.push(at(1, "Done"));
  assert.equal((await found).text, "Done");
});

await test("progress that a silent follower never delivers is read before a stall is declared", async () => {
  const docker = new FakeDocker();
  const stream = streamOf(docker);
  const log = new ContainerLog("paper", "paper", { streamOf: () => stream, fullReadMs: 60_000 });
  const found = log.waitFor(/Done/, { timeoutMs: 10_000, progress: { pattern: /Downloading/, idleMs: 100 } });
  await setTimeout(5);
  docker.printed.push(at(1, "Downloading"), at(2, "Done"));
  assert.equal((await found).text, "Done");
});

await test("a console without progress stalls after a full read", async () => {
  const docker = new FakeDocker();
  const stream = streamOf(docker);
  const log = new ContainerLog("paper", "paper", { streamOf: () => stream, fullReadMs: 60_000 });
  await assert.rejects(log.waitFor(/Done/, { timeoutMs: 10_000, progress: { pattern: /Downloading/, idleMs: 20 } }), /no progress line matching/);
  assert.equal(docker.reads, 2);
});
