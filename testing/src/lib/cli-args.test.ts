import assert from "node:assert/strict";
import test from "node:test";
import { jobArguments } from "../matrix/run";
import { stageFlags, type MatrixJob, type StageRequest } from "../matrix/plan";
import { parseArgs, type FlagTable } from "./cli-args";
import { flagsOf } from "./cli-flags";

const TABLE: FlagTable = { fresh: "boolean", expect: "value" };
const EVERY_STAGE_FLAG: StageRequest = {
  adminEmail: "owner@modl.test",
  backend: "compose",
  java: "25",
  deferSetup: true,
  voice: "svc",
  claim: true,
};

await test("a value flag takes the next word or the text after the equals sign", () => {
  assert.deepEqual(parseArgs(["cmd", "--expect", "done", "say", "hi"], TABLE), { positional: ["cmd", "say", "hi"], flags: { expect: "done" } });
  assert.deepEqual(parseArgs(["cmd", "--expect=a=b", "--fresh"], TABLE), { positional: ["cmd"], flags: { expect: "a=b", fresh: true } });
  assert.deepEqual(parseArgs(["cmd", "--expect=--now"], TABLE).flags, { expect: "--now" });
});

await test("an unknown flag is refused with the valid ones", () => {
  assert.throws(() => parseArgs(["up", "--frsh"], TABLE), /^Error: unknown flag --frsh \(valid: --fresh, --expect\)$/);
  assert.throws(() => parseArgs(["up", "--constructor"], TABLE), /^Error: unknown flag --constructor /);
});

await test("a value flag without its value is refused", () => {
  assert.throws(() => parseArgs(["cmd", "--expect"], TABLE), /^Error: --expect needs a value$/);
  assert.throws(() => parseArgs(["cmd", "--expect", "--fresh"], TABLE), /^Error: --expect needs a value$/);
});

await test("a boolean flag takes no value and leaves the next word alone", () => {
  assert.throws(() => parseArgs(["up", "--fresh=yes"], TABLE), /^Error: --fresh takes no value$/);
  assert.deepEqual(parseArgs(["up", "--fresh", "network"], TABLE), { positional: ["up", "network"], flags: { fresh: true } });
});

await test("single dashes are words of a console command, and a lone double dash passes everything after it on", () => {
  assert.deepEqual(parseArgs(["cmd", "tp", "-5", "-s", "-ab"], TABLE).positional, ["cmd", "tp", "-5", "-s", "-ab"]);
  assert.deepEqual(parseArgs(["cmd", "--fresh", "--", "say", "--fresh", "--"], TABLE), { positional: ["cmd", "say", "--fresh", "--"], flags: { fresh: true } });
});

await test("a command accepts only its own flags and help", () => {
  assert.deepEqual(parseArgs(["down", "--keep-data", "--help"], flagsOf("down")).flags, { "keep-data": true, help: true });
  assert.throws(() => parseArgs(["down", "--fresh"], flagsOf("down")), /^Error: unknown flag --fresh /);
  assert.throws(() => parseArgs(["status", "--fresh"], flagsOf("status")), /^Error: unknown flag --fresh \(valid: --help\)$/);
  assert.deepEqual(flagsOf("constructor"), { help: "boolean" });
});

await test("everything the matrix passes to a job is a flag of the scenario command", () => {
  const job: MatrixJob = {
    id: "job",
    topology: "remote",
    line: "latest",
    timingPlace: { topology: "remote", line: "latest", variant: null },
    bootPlace: { topology: "remote", line: "latest", variant: null },
    scenarios: ["smoke", "gui"],
    flags: stageFlags(EVERY_STAGE_FLAG),
    estimateSeconds: 1,
    memoryMb: 1,
    exclusive: null,
    retryFailed: true,
  };
  assert.deepEqual(parseArgs(jobArguments(job), flagsOf("scenario")), {
    positional: ["scenario", "smoke", "gui"],
    flags: {
      "up": "remote",
      "line": "latest",
      "fresh": true,
      "down": true,
      "retry-failed": true,
      "defer-setup": true,
      "claim": true,
      "backend": "compose",
      "admin-email": "owner@modl.test",
      "java": "25",
      "voice": "svc",
    },
  });
});
