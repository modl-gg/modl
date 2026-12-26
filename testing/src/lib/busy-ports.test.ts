import assert from "node:assert/strict";
import test from "node:test";
import { foreignPorts } from "./busy-ports";
import type { PortHolder } from "./docker";
import type { HostPort } from "./ports";

const PROJECT = "modl-testing-abc-standalone";
const GAME: HostPort = { port: 25700, protocol: "tcp" };
const VOICE_UDP: HostPort = { port: 25760, protocol: "udp" };
const VOICE_TCP: HostPort = { port: 25760, protocol: "tcp" };

function holder(port: HostPort, project: string): PortHolder {
  return { port: { ...port }, container: `${project}-container`, project, origin: { kind: "foreign" } };
}

await test("ports of this project's own server and voice relay are free to take over", () => {
  assert.deepEqual(foreignPorts([GAME, VOICE_UDP, VOICE_TCP], [holder(GAME, PROJECT), holder(VOICE_UDP, PROJECT), holder(VOICE_TCP, PROJECT)], PROJECT), []);
});

await test("a port held by another checkout or by no container is foreign", () => {
  assert.deepEqual(foreignPorts([GAME, VOICE_UDP], [holder(GAME, "modl-testing-def-standalone")], PROJECT), [GAME, VOICE_UDP]);
});

await test("the same number on the other protocol is another port", () => {
  assert.deepEqual(foreignPorts([VOICE_TCP], [holder(VOICE_UDP, PROJECT)], PROJECT), [VOICE_TCP]);
});

await test("a port with an own and a foreign holder is foreign", () => {
  assert.deepEqual(foreignPorts([GAME], [holder(GAME, PROJECT), holder(GAME, "other")], PROJECT), [GAME]);
});
