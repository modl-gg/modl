import assert from "node:assert/strict";
import test from "node:test";
import { LineSplitter } from "./log-source";

function split(chunks: readonly Buffer[]): string[] {
  const lines: string[] = [];
  const splitter = new LineSplitter((line) => lines.push(line));
  for (const chunk of chunks) splitter.write(chunk);
  return lines;
}

await test("a line redrawn after a carriage return stays one line", () => {
  assert.deepEqual(split([Buffer.from("ts >....\rts [ERROR]: broken\nts next\n")]), ["ts >....\rts [ERROR]: broken", "ts next"]);
});

await test("a line that arrives in pieces is put together, multibyte characters included", () => {
  const whole = Buffer.from("ts grün ✔\nts last\n");
  assert.deepEqual(split(Array.from(whole, (_, index) => whole.subarray(index, index + 1))), ["ts grün ✔", "ts last"]);
});

await test("a line cut off when the follower dies is dropped, so the next full read adds it whole", () => {
  assert.deepEqual(split([Buffer.from("ts whole\nts cut o")]), ["ts whole"]);
});
