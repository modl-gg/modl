import { patchYamlFile, readYamlValue } from "../lib/config-files";
import { CommandBlockCommands, CommandSourceMessages, ConsoleCommands, ConsolePatterns, PlayerNotices, SignCommands } from "../lib/contract";
import { isFabricLine, lineOf } from "../lib/lines";
import { FABRIC_LINE_NAMES } from "../lib/state";
import { modlConfigFile } from "../lib/topologies/server-files";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import type { TestBot } from "../lib/bots/bot";

const COMMAND_BLOCKS = "command_sources.command_blocks";
const EXECUTE_AS = "command_sources.execute_as";
const SWITCHES = [COMMAND_BLOCKS, EXECUTE_AS] as const;
const BLOCK = { x: 0, y: 200, z: 0 } as const;
const SIGN = { x: 4, y: 201, z: 1 } as const;
const MODL_RELOAD_COMPLETE = ConsolePatterns.bukkitReloadComplete;
const OUTPUT_TIMEOUT_MS = 10_000;
const OUTPUT_POLL_MS = 500;
const NO_WARNING_WAIT_MS = 3_000;
const WARN_REASON = "command source check";

interface Players {
  actor: TestBot;
  target: TestBot;
}

async function rcon(t: ScenarioContext, command: string): Promise<string> {
  const reply = await t.env.console(t.coreServer).rcon(command);
  t.evidence(`RCON ${command}`, reply);
  return reply;
}

const SNBT_ESCAPE = /\\([\\'"])/g;

function unquoteSnbt(blockData: string): string {
  return blockData.replaceAll(SNBT_ESCAPE, "$1");
}

async function runCommandBlock(t: ScenarioContext, command: string, expect: RegExp): Promise<string> {
  const { x, y, z } = BLOCK;
  await rcon(t, CommandBlockCommands.clear(x, y + 1, z));
  await rcon(t, CommandBlockCommands.clear(x, y, z));
  await rcon(t, CommandBlockCommands.place(x, y, z, command));
  await rcon(t, CommandBlockCommands.power(x, y + 1, z));
  const deadline = Date.now() + OUTPUT_TIMEOUT_MS;
  let output = "";
  while (Date.now() < deadline) {
    output = unquoteSnbt((await t.consoleExpect(CommandBlockCommands.lastOutput(x, y, z), CommandBlockCommands.blockDataReply)).matched ?? "");
    if (expect.test(output)) break;
    await t.sleep(OUTPUT_POLL_MS);
  }
  t.evidence("command block LastOutput", output);
  return output;
}

async function setSwitches(t: ScenarioContext, commandBlocks: boolean, executeAs: boolean): Promise<void> {
  patchYamlFile(modlConfigFile(t.env.server(t.coreServer).dataDir), { [COMMAND_BLOCKS]: commandBlocks, [EXECUTE_AS]: executeAs });
  await t.consoleExpect(ConsoleCommands.modlReload, MODL_RELOAD_COMPLETE);
}

async function expectWarned(t: ScenarioContext, target: TestBot, since: number): Promise<void> {
  const notice = await target.awaitMessage(PlayerNotices.warned, OUTPUT_TIMEOUT_MS, since);
  t.check(`${target.username} is warned`, PlayerNotices.warned.test(notice.text), notice.text);
}

async function expectNotWarned(t: ScenarioContext, target: TestBot, since: number): Promise<void> {
  await t.sleep(NO_WARNING_WAIT_MS);
  const notices = target.messagesSince(since).filter((message) => PlayerNotices.warned.test(message.text));
  t.check(`${target.username} is not warned`, notices.length === 0, notices.map((message) => message.text));
}

async function refusedThenAllowed(t: ScenarioContext, players: Players, fabric: boolean): Promise<void> {
  const { actor, target } = players;
  const warn = ConsoleCommands.warn(target.username, WARN_REASON);
  const warnAsActor = CommandBlockCommands.executeAs(actor.username, warn);

  await t.step("with both switches off, a command block is refused with the message naming its switch", async () => {
    await setSwitches(t, false, false);
    const since = target.lastSeq;
    t.expectMatch("LastOutput names command_sources.command_blocks", await runCommandBlock(t, warn, CommandSourceMessages.commandBlocksOff), CommandSourceMessages.commandBlocksOff);
    await expectNotWarned(t, target, since);
  });

  await t.step("with both switches off, a non-staff player gains nothing through a command block running as them", async () => {
    const since = target.lastSeq;
    t.expectMatch("LastOutput names command_sources.command_blocks", await runCommandBlock(t, warnAsActor, CommandSourceMessages.commandBlocksOff), CommandSourceMessages.commandBlocksOff);
    await expectNotWarned(t, target, since);
  });

  await t.step("with command_blocks on and /modl reload, a command block runs as the console", async () => {
    await setSwitches(t, true, false);
    const since = target.lastSeq;
    await runCommandBlock(t, warn, /./);
    await expectWarned(t, target, since);
  });

  await t.step("with execute_as off, a command block running /execute as a player is refused with the message naming it", async () => {
    const since = target.lastSeq;
    t.expectMatch("LastOutput names command_sources.execute_as", await runCommandBlock(t, warnAsActor, CommandSourceMessages.executeAsOff), CommandSourceMessages.executeAsOff);
    await expectNotWarned(t, target, since);
  });

  await t.step("with both switches on, /execute as a non-staff player runs with that player's role and is refused", async () => {
    await setSwitches(t, true, true);
    const since = target.lastSeq;
    t.expectMatch("LastOutput is the player's permission refusal", await runCommandBlock(t, warnAsActor, CommandSourceMessages.noPermission), CommandSourceMessages.noPermission);
    await expectNotWarned(t, target, since);
  });

  if (fabric) {
    await t.step("on Fabric, RCON running /execute as a player follows execute_as", async () => {
      await setSwitches(t, false, false);
      const refusedSince = target.lastSeq;
      t.expectMatch("the RCON reply names command_sources.execute_as", await rcon(t, warnAsActor), CommandSourceMessages.executeAsOff);
      await expectNotWarned(t, target, refusedSince);

      await setSwitches(t, false, true);
      const allowedSince = target.lastSeq;
      t.expectMatch("the RCON reply is the player's permission refusal", await rcon(t, warnAsActor), CommandSourceMessages.noPermission);
      await expectNotWarned(t, target, allowedSince);
    });
  } else {
    await t.step("on Paper, RCON running /execute as a player runs as RCON, never with more power", async () => {
      await setSwitches(t, false, false);
      const since = target.lastSeq;
      await rcon(t, warnAsActor);
      await expectWarned(t, target, since);
    });
  }
}

async function clickSign(t: ScenarioContext, clicker: TestBot, command: string): Promise<void> {
  const { x, y, z } = SIGN;
  await rcon(t, SignCommands.place(x, y, z, command));
  await clicker.teleportedBy(async () => rcon(t, SignCommands.standBeside(clicker.username, x, y, z)));
  await clicker.activateBlock(x, y, z);
}

async function signClicksAreRefused(t: ScenarioContext, players: Players): Promise<void> {
  const { actor, target } = players;
  const warn = ConsoleCommands.warn(target.username, WARN_REASON);
  const { x, y, z } = SIGN;

  await t.step("with both switches on, a sign click command is refused for the player who clicks it", async () => {
    await setSwitches(t, true, true);
    await rcon(t, SignCommands.platform(x, y, z));
    const clickerSince = actor.lastSeq;
    const targetSince = target.lastSeq;
    await clickSign(t, actor, warn);
    const refusal = await actor.awaitMessage(CommandSourceMessages.unrecognized, OUTPUT_TIMEOUT_MS, clickerSince);
    t.check(`${actor.username} is told modl commands cannot run from the sign`, CommandSourceMessages.unrecognized.test(refusal.text), refusal.text);
    await expectNotWarned(t, target, targetSince);
  });

  await t.step("a sign running /execute as another player is refused instead of running with that player's role", async () => {
    const since = target.lastSeq;
    await clickSign(t, actor, CommandBlockCommands.executeAs(target.username, warn));
    const refusal = await target.awaitMessage(CommandSourceMessages.unrecognized, OUTPUT_TIMEOUT_MS, since);
    t.check(`${target.username} is told modl commands cannot run from the sign`, CommandSourceMessages.unrecognized.test(refusal.text), refusal.text);
    await expectNotWarned(t, target, since);
  });
}

export const commandSources = defineScenario({
  name: "command-sources",
  description:
    "command blocks and /execute as are refused with a message naming their config.yml switch, sign click commands are always refused on Paper (also through /execute as another player), a command block runs as the console once command_sources.command_blocks is on and /modl reload ran, /execute as runs with the target player's role once command_sources.execute_as is on, and a non-staff player gains no staff power through either",
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  lines: ["latest", "1.21", ...FABRIC_LINE_NAMES],
  async run(t: ScenarioContext) {
    const file = modlConfigFile(t.env.server(t.coreServer).dataDir);
    const saved = new Map(SWITCHES.map((key): [string, unknown] => [key, readYamlValue(file, key)]));
    const { x, y, z } = BLOCK;
    try {
      const players = await t.step("a non-staff player and a target join, and the command block's chunk stays loaded", async () => {
        const actor = await t.bot(t.playerName("Blk"));
        const target = await t.bot(t.playerName("Tgt"));
        await rcon(t, CommandBlockCommands.forceload(x, z));
        return { actor, target };
      });
      const fabric = isFabricLine(lineOf(t.env.state.options));
      await refusedThenAllowed(t, players, fabric);
      if (!fabric) await signClicksAreRefused(t, players);
    } finally {
      await t.step(
        "the command block is removed and command_sources is restored",
        async () => {
          await rcon(t, CommandBlockCommands.clear(x, y + 1, z));
          await rcon(t, CommandBlockCommands.clear(x, y, z));
          await rcon(t, CommandBlockCommands.clear(SIGN.x, SIGN.y, SIGN.z));
          await rcon(t, SignCommands.clearPlatform(SIGN.x, SIGN.y, SIGN.z));
          await rcon(t, CommandBlockCommands.unforceload(x, z));
          const patches: Record<string, unknown> = {};
          const absent: string[] = [];
          for (const [key, value] of saved) {
            if (value === undefined) absent.push(key);
            else patches[key] = value;
          }
          patchYamlFile(file, patches, "", absent);
          await t.consoleExpect(ConsoleCommands.modlReload, MODL_RELOAD_COMPLETE);
        },
        { allowConsoleErrors: true },
      );
    }
  },
});
