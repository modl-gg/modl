import assert from "node:assert/strict";
import { test } from "node:test";
import { everyKindAnswered, publicNetworks, wasHandled, wasRead } from "./overload-attack";
import { bytesOf, everyBody, numberArrays, unfinishedBodies, type Body, type Payload } from "./overload-payloads";

function textOf({ before, unit, units, after }: Body): string {
  return `${before.toString()}${unit.toString().repeat(units)}${after.toString()}`;
}

function payload(payloads: readonly Payload[], withinTheLimit: boolean): Payload {
  const found = payloads.find((candidate) => (bytesOf(candidate.body) <= candidate.limitBytes) === withinTheLimit);
  assert.ok(found);
  return found;
}

await test("rate limited, refused, and oversized requests do not count as read", () => {
  const within = payload(numberArrays(), true);
  for (const status of [0, 429, 503]) assert.equal(wasRead(within, status), false);
  assert.equal(wasRead(payload(numberArrays(), false), 413), false);
  assert.equal(wasRead(within, 413), true);
  assert.equal(wasRead(within, 400), true);
});

await test("an oversized body is handled once it is refused for its size", () => {
  const oversized = payload(numberArrays(), false);
  assert.equal(wasHandled(oversized, 413), true);
  for (const status of [0, 429, 503]) assert.equal(wasHandled(oversized, status), false);
});

await test("an unfinished body counts only once the server answers for its content or its slowness", () => {
  const unfinished = payload(unfinishedBodies(), true);
  for (const status of [0, 429, 503]) assert.equal(wasRead(unfinished, status), false);
  assert.equal(wasRead(unfinished, 400), true);
  assert.equal(wasRead(unfinished, 408), true);
  assert.equal(wasRead(unfinished, 413), false);
});

await test("whole JSON bodies are valid, and no body is longer than it says", () => {
  for (const candidate of numberArrays()) JSON.parse(textOf(candidate.body));
  for (const candidate of everyBody()) assert.ok(candidate.declaredBytes === null || bytesOf(candidate.body) <= candidate.declaredBytes, candidate.label);
});

await test("a wave landed once every kind of request was answered as expected", () => {
  const report = { opened: 3, mostOpen: 2, followUpBytes: 0, firstStatuses: { health: { 200: 2 }, options: { 200: 1, 0: 5 } } };
  assert.equal(everyKindAnswered(report, 200, 1), true);
  assert.equal(everyKindAnswered(report, 200, 2), false);
  assert.equal(everyKindAnswered({ ...report, firstStatuses: { ...report.firstStatuses, silent: { 0: 9 } } }, 200, 1), false);
});

await test("every network is a different address", () => {
  assert.equal(new Set([...publicNetworks(400), ...publicNetworks(400, 400)]).size, 800);
});
