import assert from "node:assert/strict";
import test from "node:test";
import { flowPanelCount, flowReport, flowsPassed, flowsToRepeat, type FlowResult, type FlowRun } from "./flow-panels";

function result(name: string, ok: boolean, panel = "main"): FlowResult {
  return { name, ok, seconds: 1, panel, ...(ok ? {} : { error: "no button", screenshot: `/reports/${name}.png` }) };
}

const CLEAN: FlowRun = { first: [result("a", true)], alone: [], notRun: [], panelProblems: [] };
const fileName = (path: string): string => path.slice("/reports/".length);

await test("the number of flow panels follows Docker's CPUs and memory, and never exceeds the flows", () => {
  assert.equal(flowPanelCount({ cpus: 10, memoryMb: 26_000 }, 50), 4);
  assert.equal(flowPanelCount({ cpus: 4, memoryMb: 16_000 }, 50), 2);
  assert.equal(flowPanelCount({ cpus: 10, memoryMb: 4096 }, 50), 2);
  assert.equal(flowPanelCount({ cpus: 1, memoryMb: 1024 }, 50), 1);
  assert.equal(flowPanelCount({ cpus: 10, memoryMb: 26_000 }, 1), 1);
});

await test("a flow that passes alone still fails the run, and the report shows both results", () => {
  const run = { ...CLEAN, first: [result("a", true), result("b", false)], alone: [result("b", true, "again-1")] };
  assert.equal(flowsPassed(CLEAN), true);
  assert.equal(flowsPassed(run), false);
  const report = flowReport(run, fileName);
  assert.match(report, /^- \*\*FAILED\*\* b \(1 s, panel main\): no button \(\[screenshot\]\(b\.png\)\)$/m);
  assert.match(report, /^ {2}- again, alone on a fresh panel: passed b \(1 s, panel again-1\)$/m);
});

await test("a panel that fails and a flow that never ran are reported beside the finished results and fail the run", () => {
  assert.equal(flowsPassed({ ...CLEAN, notRun: ["b"] }), false);
  assert.equal(flowsPassed({ ...CLEAN, panelProblems: ["flows-2: no health"] }), false);
  const report = flowReport({ ...CLEAN, notRun: ["b"], panelProblems: ["flows-2: no health"] }, fileName);
  assert.match(report, /^- passed a/m);
  assert.match(report, /^- \*\*NOT RUN\*\* b$/m);
  assert.match(report, /^- \*\*PANEL FAILED\*\* flows-2: no health$/m);
});

await test("at most five failed flows run again, and the report says when none did", () => {
  const failed = ["a", "b", "c", "d", "e", "f"].map((name) => result(name, false));
  assert.deepEqual(flowsToRepeat(failed.slice(1)), ["b", "c", "d", "e", "f"]);
  assert.deepEqual(flowsToRepeat(failed), []);
  assert.match(flowReport({ ...CLEAN, first: failed }, fileName), /^6 flows failed\. .* at most 5 failed, so none did\.$/m);
});
