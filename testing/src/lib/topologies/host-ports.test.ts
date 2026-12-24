import assert from "node:assert/strict";
import test from "node:test";
import { serverHostPorts } from "./index";

await test("a server publishes every port of its plan, voice on UDP and TCP", () => {
  assert.deepEqual(serverHostPorts({ game: 25700, rcon: 25750, http: 18123, voice: 25760 }), [
    { port: 25700, protocol: "tcp" },
    { port: 25750, protocol: "tcp" },
    { port: 18123, protocol: "tcp" },
    { port: 25760, protocol: "udp" },
    { port: 25760, protocol: "tcp" },
  ]);
});

await test("a port the plan leaves out is not published", () => {
  assert.deepEqual(serverHostPorts({ http: 18125 }), [{ port: 18125, protocol: "tcp" }]);
});
