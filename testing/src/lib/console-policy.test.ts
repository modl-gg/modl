import assert from "node:assert/strict";
import test from "node:test";
import { isModlEntry, scanProblems } from "./console-policy";
import { PaperProblems } from "./contract";
import { parseEntries } from "./log-entries";

function consoleLines(start: string, texts: readonly string[]): ReturnType<typeof parseEntries> {
  return parseEntries(texts.map((text) => ({ ts: start, text, sectionSign: false })));
}

const PAPER_26_RELOAD_RACE = [
  "[06:14:08 ERROR]: Caught previously unhandled exception in Paper Async Command Builder Thread Pool - 1",
  "java.util.ConcurrentModificationException",
  "\tat java.base/java.util.LinkedHashMap$LinkedHashIterator.nextNode(Unknown Source) ~[?:?]",
  "\tat java.base/java.util.LinkedHashMap$LinkedValueIterator.next(Unknown Source) ~[?:?]",
  "\tat net.minecraft.commands.SuggestionBox.fillUsableCommands(SuggestionBox.java:146) ~[paper-26.4.jar:26.4-66-d949c6d]",
  "\tat net.minecraft.commands.SuggestionBox.buildUsableCommandRoot(SuggestionBox.java:134) ~[paper-26.4.jar:26.4-66-d949c6d]",
  "\tat net.minecraft.commands.Commands.lambda$sendCommands$0(Commands.java:476) ~[paper-26.4.jar:26.4-66-d949c6d]",
  "\tat java.base/java.util.concurrent.ThreadPoolExecutor.runWorker(Unknown Source) ~[?:?]",
  "\tat java.base/java.lang.Thread.run(Unknown Source) ~[?:?]",
];

const PAPER_1_21_RELOAD_RACE = [
  "[02:09:42 ERROR]: Caught previously unhandled exception :",
  "[02:09:42 ERROR]: Paper Async Command Builder Thread Pool - 1",
  "java.util.ConcurrentModificationException",
  "\tat java.base/java.util.LinkedHashMap$LinkedHashIterator.nextNode(Unknown Source) ~[?:?]",
  "\tat java.base/java.util.AbstractMap.hashCode(Unknown Source) ~[?:?]",
  "\tat com.mojang.brigadier.tree.CommandNode.hashCode(CommandNode.java:145) ~[paper-1.21.11.jar:1.21.11-132-c5eb079]",
  "\tat java.base/java.util.HashMap.put(Unknown Source) ~[?:?]",
  "\tat net.minecraft.commands.Commands.sendAsync(Commands.java:508) ~[paper-1.21.11.jar:1.21.11-132-c5eb079]",
  "\tat net.minecraft.commands.Commands.lambda$sendCommands$6(Commands.java:490) ~[paper-1.21.11.jar:1.21.11-132-c5eb079]",
  "\tat java.base/java.lang.Thread.run(Unknown Source) ~[?:?]",
];

const OTHER_ASYNC_BUILDER_FAILURE = [
  "[06:14:08 ERROR]: Caught previously unhandled exception in Paper Async Command Builder Thread Pool - 1",
  "java.lang.NullPointerException",
  "\tat net.minecraft.commands.Commands.lambda$sendCommands$0(Commands.java:476) ~[paper-26.4.jar:26.4-66-d949c6d]",
];

await test("the reload command tree race is expected on every pinned Paper line", () => {
  for (const trace of [PAPER_26_RELOAD_RACE, PAPER_1_21_RELOAD_RACE]) {
    const entries = consoleLines("2026-12-17T06:14:08.352Z", trace);
    assert.equal(scanProblems("survival", entries).length, 1);
    assert.deepEqual(scanProblems("survival", entries, [PaperProblems.reloadCommandTreeRace]), []);
  }
});

await test("another failure on Paper's command builder stays a problem during a reload", () => {
  const entries = consoleLines("2026-12-17T06:14:08.352Z", OTHER_ASYNC_BUILDER_FAILURE);
  assert.equal(scanProblems("survival", entries, [PaperProblems.reloadCommandTreeRace]).length, 1);
});

await test("modl lines are recognized in the console layout of every server software", () => {
  const layouts = [
    "[09:18:50 INFO]: [modl] Setup code: ABCD-EFGH.",
    "09:18:50 [INFO] [modl] Setup code: ABCD-EFGH.",
    "[09:18:50] [modl-embedded-server/INFO]: [modl] Setup code: ABCD-EFGH.",
    "[09:18:50] [modl-embedded-server/INFO] [modl/]: [modl] Setup code: ABCD-EFGH.",
    "[09:18:50] [modl-embedded-server/INFO] [gg.modl.minecraft.core/MODL]: [modl] Setup code: ABCD-EFGH.",
  ];
  for (const layout of layouts) assert.ok(consoleLines("t", [layout]).every(isModlEntry), layout);
  assert.ok(!consoleLines("t", ["[09:18:50] [main/INFO] [minecraft/DedicatedServer]: Starting minecraft server"]).some(isModlEntry));
});

await test("proxy-compatible-forge logging a peer that closed is not a problem, its other failures are", () => {
  const closed = consoleLines("2026-12-17T17:25:26.000Z", [
    "[17:25:26] [Netty Epoll IO #0/ERROR] [pcf/]: Exception in PacketDecoder for /10.231.21.10:54996: writevAddresses(..) failed with error(-32): Broken pipe",
    "io.netty.channel.unix.Errors$NativeIoException: writevAddresses(..) failed with error(-32): Broken pipe",
  ]);
  const reset = consoleLines("2026-12-17T17:27:09.000Z", [
    "[17:27:09] [Netty Epoll IO #1/ERROR] [pcf/]: Exception in PacketDecoder for /10.231.21.10:49992: recvAddress(..) failed with error(-104): Connection reset by peer",
  ]);
  const decoding = consoleLines("2026-12-17T17:27:10.000Z", [
    "[17:27:10] [Netty Epoll IO #1/ERROR] [pcf/]: Exception in PacketDecoder for /10.231.21.10:49992: Bad packet id 77",
  ]);
  assert.deepEqual(scanProblems("lobby", closed), []);
  assert.deepEqual(scanProblems("lobby", reset), []);
  assert.equal(scanProblems("lobby", decoding).length, 1);
});
