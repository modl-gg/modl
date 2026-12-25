import assert from "node:assert/strict";
import test from "node:test";
import { cancellableDelay } from "../lib/cancellation";
import { awaitOnEntryAndOneMember, leftServer } from "./support";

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
