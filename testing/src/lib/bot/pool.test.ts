import assert from "node:assert/strict";
import test from "node:test";
import { createLogger } from "../log";
import { TestBot, type BotStatus, type BotTarget } from "./bot";
import { BotPool } from "./pool";

const TARGET: BotTarget = { host: "127.0.0.1", port: 1, version: "1.21.11", joinTimeoutMs: 1_000 };

class FakeBot extends TestBot {
  private joined = false;
  private settle: { spawn: () => void; fail: (error: Error) => void } | null = null;

  override get connected(): boolean {
    return this.joined;
  }

  override async join(): Promise<BotStatus> {
    await new Promise<void>((resolve, reject) => {
      this.settle = { spawn: resolve, fail: reject };
    });
    this.joined = true;
    return this.status();
  }

  override quit(): void {
    this.joined = false;
    this.refuse("quit before spawn");
  }

  spawn(): void {
    this.settle?.spawn();
  }

  refuse(reason: string): void {
    this.settle?.fail(new Error(reason));
  }
}

interface FakePool {
  pool: BotPool;
  created: FakeBot[];
  latest: () => FakeBot;
}

function fakePool(): FakePool {
  const created: FakeBot[] = [];
  const pool = new BotPool(() => TARGET, createLogger("pool-test"), (username, target, logger) => {
    const bot = new FakeBot(username, target, logger);
    created.push(bot);
    return bot;
  });
  const latest = (): FakeBot => {
    const bot = created.at(-1);
    if (bot === undefined) throw new Error("the pool created no bot");
    return bot;
  };
  return { pool, created, latest };
}

await test("two joins of one name share one bot, which is listed once it joined", async () => {
  const { pool, created, latest } = fakePool();
  const joins = [pool.join("Steve"), pool.join("Steve")];
  assert.deepEqual(pool.list(), []);
  assert.equal(pool.get("Steve"), undefined);
  latest().spawn();
  const [first, second] = await Promise.all(joins);
  assert.equal(created.length, 1);
  assert.equal(first, second);
  assert.equal(await pool.join("Steve"), first);
  assert.deepEqual(pool.list(), [first]);
});

await test("quitAll ends a bot that is still joining", async () => {
  const { pool } = fakePool();
  const joining = assert.rejects(pool.join("Steve"), /quit before spawn/);
  pool.quitAll();
  await joining;
  assert.deepEqual(pool.list(), []);
});

await test("a join that fails after a newer one started leaves the newer bot in the pool", async () => {
  const { pool, created, latest } = fakePool();
  const first = assert.rejects(pool.join("Steve"), /quit before spawn/);
  assert.equal(pool.quit("Steve"), true);
  const second = pool.join("Steve");
  latest().spawn();
  await first;
  assert.equal(await second, created[1]);
  assert.equal(pool.get("Steve"), created[1]);
});

await test("a failed join can be repeated", async () => {
  const { pool, created, latest } = fakePool();
  const failed = assert.rejects(pool.join("Steve"), /server is full/);
  latest().refuse("server is full");
  await failed;
  assert.equal(pool.quit("Steve"), false);
  const repeated = pool.join("Steve");
  latest().spawn();
  assert.equal(await repeated, created[1]);
});
