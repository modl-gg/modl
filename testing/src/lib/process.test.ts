import assert from "node:assert/strict";
import test from "node:test";
import { ProcessError, runProcess } from "./process";

await test("a child that exits before reading its input fails with its exit code instead of a broken pipe", async () => {
  const input = "x".repeat(4 * 1024 * 1024);
  await assert.rejects(runProcess("sh", ["-c", "exit 3"], { input }), (error: unknown) => error instanceof ProcessError && error.message.includes("exited 3"));
});
