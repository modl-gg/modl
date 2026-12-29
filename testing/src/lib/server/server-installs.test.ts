import assert from "node:assert/strict";
import test from "node:test";
import { staleInstalls } from "./server-installs";

const ROOT = "/repo/testing/.cache/server-installs";
const ENTRIES = ["paper-26.4-66-aaaa", "paper-26.4-66-bbbb", "fabric-26.4-0.19-bbbb", "paper-1.21.11-132", ".paper-26.4-66-cccc.staging-42-x"];

await test("installs of another install procedure are stale unless a running container mounts them", () => {
  assert.deepEqual(staleInstalls(ROOT, ENTRIES, "aaaa", []), ["paper-26.4-66-bbbb", "fabric-26.4-0.19-bbbb", "paper-1.21.11-132"]);
  assert.deepEqual(staleInstalls(ROOT, ENTRIES, "aaaa", [`${ROOT}/paper-26.4-66-bbbb`, "/repo/testing/.cache/artifacts"]), ["fabric-26.4-0.19-bbbb", "paper-1.21.11-132"]);
  assert.deepEqual(staleInstalls(ROOT, ENTRIES, "aaaa", [`${ROOT}/fabric-26.4-0.19-bbbb/libraries`]), ["paper-26.4-66-bbbb", "paper-1.21.11-132"]);
  assert.deepEqual(staleInstalls(ROOT, ENTRIES, "aaaa", ["/repo/testing/.cache"]), []);
  assert.deepEqual(staleInstalls(ROOT, ENTRIES, "aaaa", [`${ROOT}/paper-26.4-66-bbbb-old`]), ["paper-26.4-66-bbbb", "fabric-26.4-0.19-bbbb", "paper-1.21.11-132"]);
});
