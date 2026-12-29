import assert from "node:assert/strict";
import test from "node:test";
import { EXPECTED_MODL_LINES, isModlEntry, mayGrowIntoProblem, rawFormattingKind, scanProblems, type RawFormattingKind } from "./console-policy";
import { PaperProblems } from "../contract/contract";
import { parseEntries, type ConsoleEntry } from "./log-entries";
import { parseOutput } from "./logs";

function consoleLines(start: string, texts: readonly string[]): ReturnType<typeof parseEntries> {
  return parseEntries(texts.map((text) => ({ ts: start, key: 0n, text, sectionSign: false })));
}

const CANARY_TIMESTAMP = "2026-01-01T00:00:00.000000000Z";

const RAW_FORMATTING_CANARIES: readonly { name: string; line: string; kind: RawFormattingKind | null }[] = [
  { name: "a modl line with a section sign code", line: "[12:00:00 INFO]: [modl] §cPlayer not found", kind: "section-sign" },
  { name: "a modl line with a section sign code inside ANSI colors", line: "[12:00:00 INFO]: [modl] \u001b[0;31;1m§cAlert\u001b[m", kind: "section-sign" },
  { name: "a modl line with an untranslated ampersand code", line: "[12:00:00 INFO]: [modl] &cPlayer not found", kind: "ampersand-code" },
  { name: "a modl line with chained ampersand codes", line: "[12:00:00 INFO]: [modl] &8[Intercept] &fSteve: hello", kind: "ampersand-code" },
  { name: "a plain modl line", line: "[12:00:00 INFO]: [modl] Player not found", kind: null },
  { name: "a Fabric modl line with an untranslated ampersand code", line: "[12:00:00] [Server thread/INFO]: [modl] &cPlayer not found", kind: "ampersand-code" },
  { name: "a plain Fabric modl line", line: "[12:00:00] [Server thread/INFO]: [modl] Player not found", kind: null },
  { name: "a modl line with a query string", line: "[12:00:00 INFO]: [modl] Release notes: https://example.com/notes?tab=1&lang=en&a=b", kind: null },
  { name: "a server kick log with a section sign code", line: "[12:00:00 INFO]: Steve lost connection: §cYou are banned", kind: null },
  { name: "a Paper 1.8.8 pre-login kick log with a section sign code", line: "[12:00:00 INFO]: com.mojang.authlib.GameProfile@7626d753[id=0ff11501-0000-0000-0000-000000000000,name=Steve,properties={},legacy=false] (/10.231.40.128:51350) lost connection: §cYou have been permanently banned", kind: null },
  { name: "a modl line naming a lost connection with a section sign code", line: "[12:00:00 INFO]: [modl] Steve (/10.0.0.1:1) lost connection: §cbanned", kind: "section-sign" },
  { name: "a chat line with an ampersand code", line: "[12:00:00 INFO]: <Steve> &cnot a modl line", kind: null },
];

const PROMPT_REDRAW_CANARIES: readonly { line: string; level: ConsoleEntry["level"]; modl: boolean }[] = [
  { line: "\u001b[m>\r \r08:41:06 [\u001b[0;34;1mINFO\u001b[m] [modl] API key generated.", level: "INFO", modl: true },
  { line: "\u001b[m>>\r \r08:45:48 [\u001b[0;31;1mSEVERE\u001b[m] java.lang.NullPointerException", level: "ERROR", modl: false },
  { line: "\u001b[m>>>\r \r08:45:49 [WARNING] [modl] Refused /glist\r", level: "WARN", modl: true },
];

function canaryKinds(line: string): (RawFormattingKind | null)[] {
  return parseEntries(parseOutput(`${CANARY_TIMESTAMP} ${line}`)).map(rawFormattingKind);
}

function promptRedrawEntries(): ConsoleEntry[] {
  return parseEntries(parseOutput(PROMPT_REDRAW_CANARIES.map((canary) => `${CANARY_TIMESTAMP} ${canary.line}`).join("\n")));
}

await test("raw formatting codes are recognized in modl lines and nowhere else", () => {
  for (const canary of RAW_FORMATTING_CANARIES) assert.deepEqual(canaryKinds(canary.line), [canary.kind], canary.name);
});

await test("console lines behind a redrawn prompt are their own entries", () => {
  assert.deepEqual(
    promptRedrawEntries().map((entry) => ({ level: entry.level, modl: isModlEntry(entry) })),
    PROMPT_REDRAW_CANARIES.map(({ level, modl }) => ({ level, modl })),
  );
});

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
  const olderNetty = consoleLines("2026-12-25T13:01:29.000Z", [
    "[13:01:29] [Netty Epoll Server IO #0/ERROR] [pcf/]: Exception in PacketDecoder for /10.231.22.10:44380: recvAddress(..) failed: Connection reset by peer",
    "io.netty.channel.unix.Errors$NativeIoException: recvAddress(..) failed: Connection reset by peer",
  ]);
  assert.deepEqual(scanProblems("lobby", closed), []);
  assert.deepEqual(scanProblems("lobby", reset), []);
  assert.deepEqual(scanProblems("lobby", olderNetty), []);
  assert.equal(scanProblems("lobby", decoding).length, 1);
});

await test("neoforge logging a peer that closed is not a problem, its other connection failures are", () => {
  const caught = (cause: string) => consoleLines("2026-12-25T13:01:29.000Z", [
    "[13:01:29] [Netty Epoll Server IO #0/ERROR] [minecraft/Connection]: Exception caught in connection",
    cause,
  ]);
  assert.deepEqual(scanProblems("lobby", caught("io.netty.channel.unix.Errors$NativeIoException: recvAddress(..) failed: Connection reset by peer")), []);
  assert.deepEqual(scanProblems("lobby", caught("io.netty.channel.unix.Errors$NativeIoException: recvAddress(..) failed with error(-104): Connection reset by peer")), []);
  assert.equal(scanProblems("lobby", caught("io.netty.handler.codec.DecoderException: Failed to decode packet")).length, 1);
});

await test("chat to a player whose connection just closed is not a problem, chat that fails otherwise is", () => {
  const undelivered = (packet: string, cause: string) => consoleLines("2026-12-25T13:44:37.000Z", [
    `[13:44:37] [Netty Epoll IO #0/WARN]: Failed to deliver packet, sending fallback clientbound/minecraft:${packet}`,
    cause,
    "\tat io.netty.channel.AbstractChannel$AbstractUnsafe.write(Object, ChannelPromise)(Unknown Source)",
  ]);
  assert.deepEqual(scanProblems("paper", undelivered("system_chat", "io.netty.channel.StacklessClosedChannelException")), []);
  assert.equal(scanProblems("paper", undelivered("system_chat", "io.netty.handler.codec.EncoderException: Failed to encode packet")).length, 1);
  assert.equal(scanProblems("paper", undelivered("disconnect", "io.netty.channel.StacklessClosedChannelException")).length, 1);
});

await test("only a warning without a stack trace yet may still grow into a problem", () => {
  const verdicts = (texts: readonly string[]) => consoleLines("2026-12-24T10:00:00Z", texts).map(mayGrowIntoProblem);
  assert.deepEqual(verdicts(["[10:00:00 INFO]: started"]), [false]);
  assert.deepEqual(verdicts(["[10:00:00 WARN]: something went wrong"]), [true]);
  assert.deepEqual(verdicts(["[10:00:00 WARN]: something went wrong", "java.lang.IllegalStateException: broken", "\tat gg.modl.Example.run(Example.java:1)"]), [false]);
  assert.deepEqual(verdicts(["[10:00:00 ERROR]: broken"]), [false]);
});

await test("a failure whose trace passes through native access or a bStats class is a problem, a failed bStats submit is not", () => {
  const failure = (first: string, frame: string) => scanProblems("paper", consoleLines("2026-12-24T09:00:00.000Z", [first, "java.lang.IllegalStateException: closed", `\tat ${frame}`]));
  assert.equal(failure("[09:00:00 ERROR]: [modl] Could not save the staff custody", "sun.misc.Unsafe.park(Unsafe.java:1)").length, 1);
  assert.equal(failure("[09:00:00 ERROR]: [modl] Could not start the panel", "org.example.bStats.Metrics.submit(Metrics.java:1)").length, 1);
  assert.equal(failure("[09:00:00 ERROR]: The server has not responded for 10 seconds! Current Thread: bStats-Metrics", "java.lang.Object.wait(Native Method)").length, 1);
  assert.deepEqual(failure("[09:00:00 WARN]: [ViaVersion] Could not submit bStats metrics data", "java.net.http.HttpClient.send(HttpClient.java:1)"), []);
});

const OPERATOR_LINES: readonly { id: string; line: string }[] = [
  { id: "database-unreachable-wait", line: "modl cannot reach its database (Connection refused); waiting up to 150 seconds for it to answer." },
  { id: "database-unreachable-stopped", line: "modl could not reach its database for 80 seconds and stopped serving to protect your data. Restart the server once the database answers." },
  { id: "database-server-old", line: "MySQL 8.0 is older than 8.4, which modl is tested with; upgrade the database server." },
  { id: "config-value-ignored", line: "logging.chat in config.yml must be true or false; using true." },
  { id: "config-value-ignored", line: "locale_config in config.yml must be a section; the defaults apply." },
  { id: "config-value-ignored", line: "proxy.packet_interception in config.yml must be auto, enabled, or disabled; using auto." },
  { id: "command-sources-config", line: "command_sources.command_blocks in config.yml must be true or false; using false." },
  { id: "gui-slot-ignored", line: "Skipping punish GUI slot 15: the menu has the slots 1 to 14" },
  { id: "gui-slot-ignored", line: "Skipping report GUI entry 'first': a slot is a number from 1 to 14" },
  { id: "gui-slot-ignored", line: "Skipping report GUI 'info': expected a mapping but got String" },
  { id: "gui-slot-ignored", line: "punish GUI slot 3: ordinal 'six' is not a number" },
  { id: "legacy-config-migration", line: "Could not move punish_gui, report_gui out of config.yml safely; leaving config.yml as it is." },
  { id: "locale-value-ignored", line: "general.answer_yes in plugins/modl/locale/en_US.yml has the wrong form (a section where a text belongs, or the reverse); using the bundled text." },
  { id: "server-features-value-ignored", line: "server-name in server-features.yml must be a name; using an empty name." },
  { id: "server-features-value-ignored", line: "stat-wipe-commands in server-features.yml has a blank entry; it is ignored." },
  { id: "replay-delivery-failures", line: "[replay] Could not attach a late replay to ticket 482913: timeout" },
  { id: "server-updates", line: "modl 3.1.0 is ready. Restart this proxy to finish the update." },
  { id: "server-updates", line: "modl 3.1.0 is being downloaded for this server. Restart this server once it is ready." },
  { id: "server-updates", line: "The modl server is updated next. modl reconnects on its own afterwards." },
  { id: "server-updates", line: "modl 3.0.0 could not be put back: modl could not write /server/plugins/modl.jar (Read-only file system)." },
  { id: "server-updates", line: "modl 3.0.0 could not be put back: the data of the panel on this server already belongs to modl 3.1.0." },
  { id: "server-updates", line: "modl could not write /server/plugins/modl/updates/plugin-update.json (No space left on device), so it may lose track of its last update." },
  { id: "server-updates", line: "This server now runs modl 3.1.0 (before: 3.0.0)." },
  { id: "server-updates", line: "modl 3.1.0 cannot be installed on this server: it needs Java 21, but this server runs Java 17." },
  { id: "server-updates", line: "modl 3.1.0 did not start (modl failed to start). Restart this server to return to modl 3.0.0." },
  { id: "server-updates", line: "modl 3.1.0 did not start on this server, so modl 3.0.0 is back. Reason: modl failed to start" },
  { id: "server-updates", line: "The update to modl 3.1.0 was cancelled. Restart this server to return to modl 3.0.0." },
  {
    id: "server-updates",
    line: "modl 3.0.0 was put back on this server, so modl 3.1.0 is not installed again until you press Try again in Panel > Settings > System > Updates.",
  },
  { id: "updates", line: "modl 3.0.2, installed with Update now, runs in place of this modl 3.0.0. To go back to 3.0.0, stop modl and move plugins/modl/server/updates/committed.json away." },
];

await test("each operator line belongs to the console rule made for it", () => {
  for (const { id, line } of OPERATOR_LINES) {
    assert.equal(EXPECTED_MODL_LINES.find((rule) => rule.pattern.test(line))?.id, id, line);
  }
});
