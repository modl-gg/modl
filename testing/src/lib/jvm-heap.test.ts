import assert from "node:assert/strict";
import test from "node:test";
import { heapUsedMegabytes, maxHeapFlagMegabytes } from "./jvm-heap";

const JAVA_21_HEAP_INFO = [
  "7:",
  " garbage-first heap   total 262144K, used 6111K [0x00000000f0000000, 0x0000000100000000)",
  "  region size 1024K, 5 young (5120K), 0 survivors (0K)",
  " Metaspace       used 1592K, committed 1792K, reserved 1114112K",
].join("\n");

const JAVA_25_HEAP_INFO = [
  "6:",
  "garbage-first heap   total reserved 262144K, committed 262144K, used 7311K [0x00000000f0000000, 0x0000000100000000)",
].join("\n");

await test("the G1 heap in use is read from GC.heap_info on Java 21 and Java 25", () => {
  assert.equal(heapUsedMegabytes(JAVA_21_HEAP_INFO), 6);
  assert.equal(heapUsedMegabytes(JAVA_25_HEAP_INFO), 7);
});

await test("an answer without a G1 heap line is refused", () => {
  assert.throws(() => heapUsedMegabytes("12345: com.sun.tools.attach.AttachNotSupportedException"), /no G1 heap line/);
});

await test("the maximum heap is read from VM.flags", () => {
  const flags = "7:\n-XX:CICompilerCount=2 -XX:InitialHeapSize=33554432 -XX:MaxHeapSize=1073741824 -XX:+UseG1GC";
  assert.equal(maxHeapFlagMegabytes(flags), 1024);
  assert.throws(() => maxHeapFlagMegabytes("7:\n-XX:+UseG1GC"), /no MaxHeapSize/);
});
