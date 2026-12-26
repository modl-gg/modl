import assert from "node:assert/strict";
import { spawn, type ChildProcess } from "node:child_process";
import { existsSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { type TestContext } from "node:test";
import { pathToFileURL } from "node:url";
import { z } from "zod";
import { SOURCE_DIR } from "../paths";
import { ownProcessAlive, removePath } from "../util";
import { BotDaemonClient, type BotDaemonHome } from "./daemon-client";

const UNUSED_PORT = 9;
const SLEEPING_SCRIPT = "setInterval(() => undefined, 1000);\n";
const STUBBORN_SCRIPT = `process.on("SIGTERM", () => undefined);\n${SLEEPING_SCRIPT}process.stdout.write("ready");\n`;
const RECORD = z.object({ pid: z.number() });

function daemonHome(t: TestContext): BotDaemonHome {
  const directory = mkdtempSync(join(tmpdir(), "modl-botd-"));
  t.after(() => {
    removePath(directory);
  });
  return { directory, file: join(directory, "botd.json"), log: join(directory, "botd.log"), spawnLock: join(directory, "botd.lock"), script: join(directory, "botd.mjs") };
}

function record(home: BotDaemonHome, pid: number): void {
  writeFileSync(home.file, JSON.stringify({ pid, port: UNUSED_PORT, token: "token", startedAt: "" }));
}

function pidOf(child: ChildProcess): number {
  if (child.pid === undefined) throw new Error("the child did not start");
  return child.pid;
}

function childRunning(t: TestContext, script: string): ChildProcess {
  const child = spawn(process.execPath, [script], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => child.kill("SIGKILL"));
  return child;
}

function writeDaemonScript(home: BotDaemonHome): void {
  const server = pathToFileURL(join(SOURCE_DIR, "lib", "bots", "daemon-server.ts")).href;
  writeFileSync(home.script, `
    import { serveBotDaemon } from ${JSON.stringify(server)};
    const silent = () => undefined;
    serveBotDaemon({
      file: ${JSON.stringify(home.file)},
      idleTimeoutMs: 60000,
      logger: { debug: silent, info: silent, warn: silent, error: silent },
      health: () => ({}),
      onShutdown: silent,
      routes: { "GET /bots": () => ["Steve"] },
    });
  `);
}

await test("a daemon that never answers counts as running and is stopped, even when it ignores the polite signal", async (t) => {
  const home = daemonHome(t);
  writeFileSync(home.script, STUBBORN_SCRIPT);
  const child = childRunning(t, home.script);
  await new Promise((resolve) => child.stdout?.once("data", resolve));
  record(home, pidOf(child));
  const client = new BotDaemonClient(home);

  assert.equal(await client.running(), true);
  assert.deepEqual(await client.status(), { running: true, pid: child.pid });
  assert.deepEqual(await client.stop(), { wasRunning: true, stopped: true });
  assert.equal(ownProcessAlive(pidOf(child)), false);
  assert.equal(existsSync(home.file), false);
});

await test("a record of a process that ended is no daemon", async (t) => {
  const home = daemonHome(t);
  writeFileSync(home.script, "");
  const child = childRunning(t, home.script);
  await new Promise((resolve) => child.once("exit", resolve));
  record(home, pidOf(child));

  assert.deepEqual(await new BotDaemonClient(home).stop(), { wasRunning: false, stopped: true });
  assert.equal(existsSync(home.file), false);
});

await test("a process of another program that took the pid is never signalled", async (t) => {
  const home = daemonHome(t);
  const foreign = join(home.directory, "foreign.mjs");
  writeFileSync(foreign, SLEEPING_SCRIPT);
  const child = childRunning(t, foreign);
  record(home, pidOf(child));

  assert.deepEqual(await new BotDaemonClient(home).stop(), { wasRunning: false, stopped: true });
  assert.equal(ownProcessAlive(pidOf(child)), true);
});

await test("the first request starts one daemon, the next one uses it, and stop ends it", async (t) => {
  const home = daemonHome(t);
  writeDaemonScript(home);
  const client = new BotDaemonClient(home);
  t.after(async () => client.stop());

  assert.deepEqual(await client.request("GET", "/bots"), ["Steve"]);
  const started = RECORD.parse(JSON.parse(readFileSync(home.file, "utf8"))).pid;
  assert.deepEqual(await client.request("GET", "/bots"), ["Steve"]);
  assert.deepEqual(await client.status(), { running: true, pid: started, bots: ["Steve"] });
  assert.equal(existsSync(home.spawnLock), false);
  assert.deepEqual(await client.stop(), { wasRunning: true, stopped: true });
  assert.equal(ownProcessAlive(started), false);
});
