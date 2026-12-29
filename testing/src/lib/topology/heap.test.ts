import assert from "node:assert/strict";
import test from "node:test";
import { heapMegabytes } from "./compose";

await test("the heap is the container limit minus the non-heap reserve", () => {
  assert.equal(heapMegabytes({ limit: "3g", nonHeapMb: 1536 }), 1536);
  assert.equal(heapMegabytes({ limit: "1664m", nonHeapMb: 576 }), 1088);
});

await test("a reserve that leaves too little heap is refused", () => {
  assert.throws(() => heapMegabytes({ limit: "1g", nonHeapMb: 900 }), /leaves 124 MB of heap/);
});
