import { CommandErrorMessages, ConsoleCommands, PlayerCommands } from "../lib/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

const UNKNOWN_PUNISHMENT_ID = "ZZZZZZZZ";
const EXTRA_INPUT = "extra";
const PLAYER_REPLY_TIMEOUT_MS = 8000;

function expectNoParserText(t: ScenarioContext, lines: readonly string[]): void {
  const parserLines = lines.filter((line) => CommandErrorMessages.serverParser.test(line));
  t.check("the server's command parser did not answer", parserLines.length === 0, parserLines);
}

async function expectConsoleAnswer(t: ScenarioContext, command: string, answer: RegExp): Promise<void> {
  const result = await t.consoleExpect(command, answer);
  expectNoParserText(t, result.lines);
}

export const commandErrors = defineScenario({
  name: "command-errors",
  description: "incomplete or mistyped modl commands reach modl on every platform and are answered with its own localized command errors, never with the server's command parser text, and a player's tab completion lists the online players",
  topologies: ["standalone", "network", "network-bungee", "remote"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    await t.step("the console gets modl's missing argument error for /ban without a player", async () =>
      expectConsoleAnswer(t, ConsoleCommands.banWithoutTarget, CommandErrorMessages.missingArgument("ban")),
    );

    await t.step("the console gets modl's unknown subcommand error for a mistyped /modl subcommand", async () =>
      expectConsoleAnswer(t, ConsoleCommands.unknownModlSubcommand, CommandErrorMessages.unknownSubcommand(ConsoleCommands.unknownModlSubcommand)),
    );

    await t.step("the console gets modl's too many arguments error for input after the last parameter", async () =>
      expectConsoleAnswer(t, ConsoleCommands.modlHelpWithExtraInput(EXTRA_INPUT), CommandErrorMessages.tooManyArguments(EXTRA_INPUT)),
    );

    await t.step("a #-prefixed punishment id reaches /inspect", async () =>
      expectConsoleAnswer(t, ConsoleCommands.inspectPunishment(UNKNOWN_PUNISHMENT_ID), CommandErrorMessages.punishmentNotFound(UNKNOWN_PUNISHMENT_ID)),
    );

    const player = await t.step("a player joins", async () => t.bot(t.playerName("Cmd")));

    await t.step("a player's tab completion of /report offers the online players", async () => {
      const matches = await player.tabComplete("/report ");
      t.check("the completion lists the player", matches.includes(player.username), matches);
    });

    await t.step("a player gets modl's missing argument error for /report without a player", async () => {
      const expected = CommandErrorMessages.missingArgument("report");
      const replies = (await player.runCommand(PlayerCommands.reportWithoutTarget, { expect: expected, timeoutMs: PLAYER_REPLY_TIMEOUT_MS })).map((message) => message.text);
      t.check("the reply names the missing argument and the usage", replies.some((text) => expected.test(text)), replies);
      expectNoParserText(t, replies);
    });
  },
});
