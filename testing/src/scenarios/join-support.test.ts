import assert from "node:assert/strict";
import test from "node:test";
import { JoinRefusedError, TestBot } from "../lib/bot/bot";
import { cancellableDelay } from "../lib/cancellation";
import type { Logger } from "../lib/log";
import { parseLine, type LogLine } from "../lib/console/log-lines";
import { awaitOnEntryAndOneMember, expectJoinRefused, leftServer, viaDropOf, type JoinRefusalContext } from "./join-support";

await test("a player leaving is read from the console of every platform", () => {
  const lines = [
    "[02:56:39 INFO]: Steve lost connection: Disconnected",
    "[23:13:33] [Server thread/INFO] [minecraft/ServerGamePacketListenerImpl]: Steve lost connection: Disconnected",
    "[02:38:10 INFO]: [connected player] Steve (/10.231.23.128:54344) has disconnected",
    "01:05:11 [INFO] [Steve] -> UpstreamBridge has disconnected",
  ];
  for (const line of lines) assert.match(line, leftServer("Steve"));
});

await test("another player's quit, a join, and a server switch are not a player leaving", () => {
  const lines = [
    "[02:56:39 INFO]: Steve2 lost connection: Disconnected",
    "[02:56:39 INFO]: NotSteve lost connection: Disconnected",
    "[02:38:10 INFO]: [connected player] Steve (/10.231.23.128:54344) has connected",
    "[02:38:10 INFO]: [server connection] Steve -> lobby has disconnected",
    "01:05:11 [INFO] [Steve] <-> DownstreamBridge <-> [lobby] has disconnected",
  ];
  for (const line of lines) assert.doesNotMatch(line, leftServer("Steve"));
});

await test("a player has left once the entry server and one member say so, and the other members are not waited for", async () => {
  let stopped: () => void = () => undefined;
  const givenUp = new Promise<void>((resolve) => {
    stopped = resolve;
  });
  const never = async () => cancellableDelay(60_000).catch((error: unknown) => {
    stopped();
    throw error;
  });
  await awaitOnEntryAndOneMember(async () => Promise.resolve(), [never, async () => Promise.resolve()]);
  await givenUp;
  await awaitOnEntryAndOneMember(async () => Promise.resolve(), []);
});

await test("a player who never left the entry server or any member fails the wait and names what was missing", async () => {
  const missing = (server: string) => async () => Promise.reject(new Error(`${server} printed nothing`));
  const seen = async () => Promise.resolve();
  await assert.rejects(awaitOnEntryAndOneMember(missing("proxy"), [seen]), /proxy printed nothing/);
  await assert.rejects(awaitOnEntryAndOneMember(seen, [missing("lobby"), missing("survival")]), /lobby printed nothing; survival printed nothing/);
});

const VIA_ERROR = "Internal Exception: io.netty.handler.codec.EncoderException: java.lang.IllegalStateException: The plugin classloader for ViaVersion has thrown a zip file error.";

function consoleLine(at: string, text: string): LogLine {
  const line = parseLine(`2026-12-27T${at}Z [${at.slice(0, 8)} INFO]: ${text}`);
  assert.ok(line !== null);
  return line;
}

await test("a player ViaVersion dropped is recognized by its error, or by a connection that closed beside another player's error", () => {
  const lines = [
    consoleLine("02:18:21.118", "Muted lost connection: Disconnected"),
    consoleLine("02:18:21.137", `Listener lost connection: ${VIA_ERROR}`),
  ];
  assert.match(viaDropOf("Listener", lines) ?? "", /^\[02:18:21 INFO\]: Listener lost connection: Internal Exception/);
  assert.match(viaDropOf("Muted", lines) ?? "", /Muted lost connection: Disconnected \(beside .*Listener lost connection/);
  assert.equal(viaDropOf("Stayed", lines), null);
});

await test("a player who left without ViaVersion's error, or long before it, was not dropped by ViaVersion", () => {
  const quit = consoleLine("02:18:18.118", "Muted lost connection: Disconnected");
  assert.equal(viaDropOf("Muted", [quit]), null);
  assert.equal(viaDropOf("Muted", [quit, consoleLine("02:18:21.137", `Listener lost connection: ${VIA_ERROR}`)]), null);
  const banned = consoleLine("02:18:21.118", "Muted lost connection: You are banned");
  assert.equal(viaDropOf("Muted", [banned, consoleLine("02:18:21.137", `Listener lost connection: ${VIA_ERROR}`)]), null);
});

const silent: Logger = { debug: () => undefined, info: () => undefined, warn: () => undefined, error: () => undefined };

interface JoinAttempts {
  readonly context: JoinRefusalContext;
  readonly joined: string[];
  readonly quit: string[];
  readonly checks: boolean[];
}

function joining(outcome: (username: string) => TestBot): JoinAttempts {
  const joined: string[] = [];
  const quit: string[] = [];
  const checks: boolean[] = [];
  return {
    joined,
    quit,
    checks,
    context: {
      bot: async (username) => {
        joined.push(username);
        return Promise.resolve().then(() => outcome(username));
      },
      quitBot: (username) => {
        quit.push(username);
      },
      evidence: () => undefined,
      expectMatch: (_name, actual, pattern) => {
        const matches = pattern.test(String(actual));
        checks.push(matches);
        return matches;
      },
      fail: (message) => {
        throw new Error(message);
      },
    },
  };
}

function refusing(reason: string, kind: "kicked" | "unreachable"): JoinAttempts {
  return joining((username) => {
    throw new JoinRefusedError(username, reason, kind);
  });
}

const BANNED = /You are banned/;

await test("an admitted player fails the refusal at once, after one join, and leaves again", async () => {
  const attempts = joining((username) => new TestBot(username, { host: "localhost", port: 1, version: "1.21.4", joinTimeoutMs: 1 }, silent));
  await assert.rejects(expectJoinRefused(attempts.context, "Steve", BANNED), /Steve was allowed to join/);
  assert.deepEqual(attempts.joined, ["Steve"]);
  assert.deepEqual(attempts.quit, ["Steve"]);
});

await test("a server that cannot be reached is no refusal", async () => {
  const attempts = refusing("connect ECONNREFUSED 127.0.0.1:25565", "unreachable");
  await assert.rejects(expectJoinRefused(attempts.context, "Steve", BANNED), /the connection failed: connect ECONNREFUSED/);
  assert.deepEqual(attempts.joined, ["Steve"]);
  assert.deepEqual(attempts.checks, []);
});

await test("a kick with another text fails the check", async () => {
  const attempts = refusing("You are not whitelisted on this server!", "kicked");
  await expectJoinRefused(attempts.context, "Steve", BANNED);
  assert.deepEqual(attempts.checks, [false]);
});

await test("a kick with the expected text returns its reason", async () => {
  const attempts = refusing("You are banned for: griefing", "kicked");
  assert.equal(await expectJoinRefused(attempts.context, "Steve", BANNED), "You are banned for: griefing");
  assert.deepEqual(attempts.checks, [true]);
  assert.deepEqual(attempts.quit, []);
});

await test("any other error of the join is not hidden", async () => {
  const attempts = joining(() => {
    throw new Error("the pool is closed");
  });
  await assert.rejects(expectJoinRefused(attempts.context, "Steve", BANNED), /the pool is closed/);
});
