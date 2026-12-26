import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { connect, createServer } from "node:net";
import { join } from "node:path";
import test from "node:test";
import { CONTAINER_ASSETS_DIR } from "../paths";

const START_TIMEOUT_MS = 20_000;
const STOP_TIMEOUT_MS = 5000;
const LISTENING = "voice-relay listening";

async function freePort(): Promise<number> {
  const server = createServer();
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  const address = server.address();
  assert.ok(address !== null && typeof address === "object");
  server.close();
  await once(server, "close");
  return address.port;
}

await test("the voice relay ends at once when it is asked to stop, an open connection included", async () => {
  const port = await freePort();
  const relay = spawn(process.execPath, [join(CONTAINER_ASSETS_DIR, "voice-relay.mjs")], {
    env: { ...process.env, VOICE_RELAY_PORT: String(port), VOICE_RELAY_TARGET: "127.0.0.1" },
    stdio: ["ignore", "pipe", "inherit"],
  });
  try {
    const output: unknown[] = await once(relay.stdout, "data", { signal: AbortSignal.timeout(START_TIMEOUT_MS) });
    assert.ok(String(output[0]).includes(LISTENING));
    const client = connect(port, "127.0.0.1");
    client.on("error", () => client.destroy());
    await once(client, "connect");
    const ended = once(relay, "exit", { signal: AbortSignal.timeout(STOP_TIMEOUT_MS) });
    relay.kill("SIGTERM");
    assert.deepEqual(await ended, [0, null]);
    client.destroy();
  } finally {
    relay.kill("SIGKILL");
  }
});
