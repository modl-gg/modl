import { z } from "zod";
import { artifactStatuses, ensureArtifacts, knownArtifacts, removeSupersededArtifacts } from "./lib/artifacts";
import { BOT_ACTIONS } from "./lib/bot/actions";
import { exitAfterOutput, flagPositiveInteger, flagSet, flagText, parseArgs, printOut, type ParsedArgs } from "./lib/cli-args";
import { flagsOf } from "./lib/cli-flags";
import { botDaemonStatus, botRequest, stopBotDaemon } from "./lib/bot/daemon-client";
import { Environment } from "./lib/environment/environment";
import { down, status, up } from "./lib/environment/lifecycle";
import { HTTP_AUTH, HTTP_METHOD } from "./lib/panel/http";
import { consoleAudits, consoleErrors, markLogs, queryLogs, type LogQuery } from "./lib/console/inspect";
import { interruptOnSignal, SignalInterruption } from "./lib/interruption";
import { createLogger } from "./lib/log";
import type { SetupCodeSource } from "./lib/panel/instance";
import { doctorReport, instanceOverview } from "./lib/environment/overview";
import { errorDetail, offlineUuid } from "./lib/util";
import { runSuite, scenarioCatalog, scenarioMatrix, suiteAutoUp } from "./scenarios/index";
import { ALL_TIERS, COVERED_TIERS, LOAD_TIER, MATRIX_TIERS, matrixRequest, planMatrix, runMatrix } from "./matrix/index";
import { lineChoices } from "./lib/server/lines";
import { resolvedUpOptions, UP_REQUEST_FIELDS, type UpRequestFields } from "./lib/environment/up-request";
import { MOD_LOADERS } from "./lib/server/mod-targets";

const logger = createLogger("modl-testing");

function chosenFlag(flags: ParsedArgs["flags"], key: string): true | undefined {
  return flagSet(flags, key) ? true : undefined;
}

function upRequestFrom(flags: ParsedArgs["flags"]): UpRequestFields {
  return UP_REQUEST_FIELDS.parse({
    fresh: chosenFlag(flags, "fresh"),
    adminEmail: flagText(flags, "admin-email"),
    backend: flagText(flags, "backend"),
    proxyPacketEvents: flagSet(flags, "without-proxy-packetevents") ? false : undefined,
    line: flagText(flags, "line"),
    java: flagText(flags, "java"),
    fabricLoader: flagText(flags, "fabric-loader"),
    deferSetup: chosenFlag(flags, "defer-setup"),
    updateFixture: chosenFlag(flags, "update-fixture"),
    realClient: chosenFlag(flags, "real-client"),
    voice: flagText(flags, "voice"),
  });
}

function setupCodeSource(flags: ParsedArgs["flags"]): SetupCodeSource {
  return flagSet(flags, "file") ? "file" : "console";
}

function logLevel(flags: ParsedArgs["flags"]): LogQuery["level"] {
  const level = flagText(flags, "level");
  if (level === undefined || level === "warn" || level === "error") return level;
  throw new Error(`--level must be warn or error, not ${level}`);
}

const out = printOut;

const HELP = `modl testing harness (Docker Minecraft servers + Mineflayer bots)

A flag takes its value as --name value or --name=value; everything after a lone -- is passed on as it is, which a command
with a word that starts with -- needs: npm run cli -- cmd --server paper -- say --hello

Environment
  up <standalone|network|network-bungee|remote> [--line ${lineChoices().join("|")}] [--fresh] [--admin-email <email>]
     [--backend jar|compose] [--without-proxy-packetevents] [--java <feature version, at least the line's>]
     [--defer-setup]                    leave the claim (or owner sign-in) to a scenario or the panel; see connect
     [--update-fixture]                 build and sign test releases and add their mirror; the update scenarios need it
     [--real-client]                    add ViaVersion and ViaBackwards to the standalone Paper for a newer real client
     [--voice svc|plasmo|none]          voice chat plugin on the servers (and its proxy relay on networks); voice UDP ports
                                        25760 (standalone), 25761 (network), 25762 (remote), plus 1000 per lane slot
     [--fabric-loader newest|<version>] Fabric lines only: this Fabric Loader instead of the version catalog's (newest: the
                                        newest stable release on meta.fabricmc.net, resolved at up and not checksum-pinned)
  lines                                 platform lines: pins, Java, topologies and the scenarios that apply
  down [--keep-data]                    stop everything, verify nothing is left (data removed unless --keep-data)
  status | doctor
  restart|stop|start|kill <server>      lifecycle of one server (see status for names)
  connect                               after up --defer-setup: owner session, then connect the servers that need the API key
  deps fetch|list                       pinned third-party jars (Paper, Folia, Velocity, BungeeCord, PacketEvents, the Fabric server
                                        and mods, and the NeoForge and Forge installers); fetch also removes jars that are not pinned anymore

Consoles and logs
  cmd <command...> [--server S] [--expect RE] [--timeout MS]   console command via stdin, prints new console lines
  rcon <server> <command...>            Paper RCON command, prints the direct reply
  logs [server] [--tail N] [--grep RE] [--since-mark] [--level warn|error]
  mark                                  remember log positions for --since-mark
  errors [server...] [--since-mark]     ERROR/FATAL and exception warnings (benign noise filtered)
  audit [server...] [--since-mark]      console policy audit: noise and unexpected modl lines

Panel and backend
  instance                              panel URL (for Playwright), setup phase, setup code and code file, owner
  login                                 ensure an owner session (claim, owner sign-in code or console login code)
  setup-code [--file]                   latest setup code from the console (or read the code file)
  api <METHOD> <path> [json] [--auth session|api-key|none]
  link-code                             create a Minecraft link code for the owner

Bots (kept alive by a background daemon between calls)
  bot join <name> | bot quit <name> | bot list | bot stop | bot actions
  bot do <name> <action> [key=value ...]
  bot run <name> <command...>          run a command and print the replies
  bot say <name> <message...>

Scenarios
  scenario <name...|all> [--up <topology>] [--down] [--claim] [--retry-failed] [up flags]   --down also tears down on Ctrl+C; --claim boots with the setup deferred, then connects the servers and finishes the setup before the first scenario, and fails when a console prints a problem meanwhile; --retry-failed runs a failed scenario once more and reports a pass as flaky
  list
  matrix [--tier ${MATRIX_TIERS.join("|")}|${ALL_TIERS}] [--only <scenario,...>] [--lines <line,...>] [--failed|--continue]
         [--lanes <n>] [--memory <MB>] [--plan]
                                        run scenario jobs on parallel lanes (each boots fresh and tears down), longest first,
                                        as many at once as the lanes and Docker's memory allow; writes reports/matrix/<time>/summary.md;
                                        quick: standalone and network on latest; ci: standalone only; full: every Paper line and topology;
                                        ${MOD_LOADERS.join(", ")}: every line of that mod loader standalone, and the oldest and newest
                                        line that offers network or remote also there;
                                        ${LOAD_TIER}: the load scenarios at the places full, ${MOD_LOADERS.join(", ")} give them;
                                        live-load jobs run beside each other, replay-load and voice-load with nothing beside them;
                                        a live-load job that does not pass beside others runs once more alone at the end;
                                        those tiers leave them out and say so; a result that stays inconclusive is not proven and fails this tier;
                                        every server the jobs need is installed once before the first job starts;
                                        a scenario's coverage decides whether it repeats on every line and topology or runs once;
                                        long jobs are split into parts by the timings learned in .cache/scenario-timings.json;
                                        ${COVERED_TIERS.join(", ")} can share one run: --tier full,fabric, or --tier ${ALL_TIERS} for all of them;
                                        --only and --lines run a part of the tier; --failed runs only what did not pass, or never ran, in the
                                        saved runs of the last 14 days, on whatever build is there now;
                                        --continue leaves out what passed in the last 3 days on exactly the same code, built files, and settings
                                        (not for ${LOAD_TIER}); leave it out for the run before a release;
                                        --lanes defaults to one per 2 Docker CPUs (at most 5); lane n uses port slot n (MODL_TEST_SLOT);
                                        --memory is Docker's memory in MB (default: what Docker reports); with --lanes and --memory nothing asks Docker;
                                        --plan prints the jobs, the planned time, and the scenarios no tier runs with their reason, without running
                                        anything (without Docker, capacity stays unknown);
                                        a failure that matches an entry of known-breakages.json counts as known broken, a pass there fails

Wiki videos
  video <id...|all>                     boot each video's topology fresh, record it, tear down (runtime data removed);
                                        writes reports/video/ and src/video/manifest.json
  video-voices                          render the narration voice samples to reports/video/voice-samples/
`;

const KEY_VALUE_OBJECT = z.record(z.string(), z.unknown());

function keyValues(parts: readonly string[]): Record<string, unknown> {
  const joined = parts.join(" ").trim();
  if (joined.startsWith("{")) return KEY_VALUE_OBJECT.parse(JSON.parse(joined));
  return Object.fromEntries(
    parts.map((part) => {
      const separator = part.indexOf("=");
      if (separator <= 0) throw new Error(`expected key=value, got '${part}'`);
      return [part.slice(0, separator), part.slice(separator + 1)];
    }),
  );
}

async function botCommand(positional: string[]): Promise<unknown> {
  const [sub, name, ...rest] = positional;
  switch (sub) {
    case "join":
      return botRequest("POST", "/bots", { name }, 120_000);
    case "quit":
      return botRequest("POST", "/quit", { name });
    case "list":
      return botDaemonStatus();
    case "stop":
      return stopBotDaemon();
    case "actions":
      return Object.keys(BOT_ACTIONS);
    case "do": {
      const [action, ...args] = rest;
      return botRequest("POST", "/do", { name, action, args: keyValues(args) }, 180_000);
    }
    case "run":
      return botRequest("POST", "/do", { name, action: "command", args: { command: rest.join(" ") } });
    case "say":
      return botRequest("POST", "/do", { name, action: "chat", args: { message: rest.join(" ") } });
    case undefined:
    default:
      throw new Error(`unknown bot subcommand '${sub ?? ""}'`);
  }
}

async function main(argv: readonly string[]): Promise<number> {
  const { positional, flags } = parseArgs(argv, flagsOf(argv[0]));
  const [command, ...rest] = positional;
  if (!command || command === "help" || flagSet(flags, "help")) {
    process.stdout.write(HELP);
    return 0;
  }
  const environment = () => Environment.current(logger);
  switch (command) {
    case "up": {
      const report = await up(await resolvedUpOptions({ ...upRequestFrom(flags), topology: rest[0] ?? "" }, logger), logger);
      out(report);
      return report.problems.length > 0 ? 2 : 0;
    }
    case "down": {
      const report = await down({ keepData: flagSet(flags, "keep-data") }, logger);
      out(report);
      return report.clean ? 0 : 1;
    }
    case "status":
      out(await status(logger));
      return 0;
    case "doctor":
      out(await doctorReport());
      return 0;
    case "restart":
    case "stop":
    case "start":
    case "kill": {
      const server = rest[0];
      if (!server) throw new Error(`usage: ${command} <server>`);
      const env = environment();
      const result =
        command === "restart"
          ? await env.restart(server)
          : command === "stop"
            ? await env.stopGracefully(server)
            : command === "start"
              ? await env.start(server)
              : await env.kill(server);
      out(result);
      return 0;
    }
    case "deps": {
      if (rest[0] === "fetch") {
        await ensureArtifacts(knownArtifacts(), logger);
        removeSupersededArtifacts(logger);
      }
      out(await artifactStatuses());
      return 0;
    }
    case "cmd": {
      const env = environment();
      const expect = flagText(flags, "expect");
      out(
        await env.console(flagText(flags, "server")).run(rest.join(" "), {
          expect: expect ? new RegExp(expect, "i") : undefined,
          timeoutMs: flagPositiveInteger(flags, "timeout"),
        }),
      );
      return 0;
    }
    case "rcon": {
      const [server, ...words] = rest;
      if (!server) throw new Error("usage: rcon <server> <command...>");
      out(await environment().console(server).rcon(words.join(" ")));
      return 0;
    }
    case "logs": {
      const env = environment();
      const lines = await queryLogs(env, {
        server: rest[0] ?? env.state.coreServer,
        tail: flagPositiveInteger(flags, "tail"),
        grep: flagText(flags, "grep"),
        sinceMark: flagSet(flags, "since-mark"),
        level: logLevel(flags),
      });
      out(lines.join("\n"));
      return 0;
    }
    case "mark":
      out(await markLogs(environment()));
      return 0;
    case "errors":
      out(await consoleErrors(environment(), rest, flagSet(flags, "since-mark")));
      return 0;
    case "audit":
      out(await consoleAudits(environment(), rest, flagSet(flags, "since-mark")));
      return 0;
    case "instance":
      out(await instanceOverview(environment()));
      return 0;
    case "login":
      out(await environment().instance.ensureOwnerSession());
      return 0;
    case "setup-code":
      out(await environment().instance.setupCode(setupCodeSource(flags)));
      return 0;
    case "connect":
      out(await environment().connectServers());
      return 0;
    case "api": {
      const [rawMethod, path, ...body] = rest;
      if (!rawMethod || !path) throw new Error("usage: api <METHOD> <path> [json]");
      const method = HTTP_METHOD.safeParse(rawMethod.toUpperCase());
      if (!method.success) throw new Error(`unknown HTTP method '${rawMethod}' (${HTTP_METHOD.options.join("|")})`);
      const rawAuth = flagText(flags, "auth") ?? "session";
      const auth = HTTP_AUTH.safeParse(rawAuth);
      if (!auth.success) throw new Error(`unknown --auth '${rawAuth}' (${HTTP_AUTH.options.join("|")})`);
      const json: unknown = body.length > 0 ? JSON.parse(body.join(" ")) : undefined;
      const result = await environment().instance.apiWithCredentials(path, { method: method.data, json, auth: auth.data });
      out({ status: result.status, contentType: result.contentType, body: result.json ?? result.text });
      return result.status < 400 ? 0 : 1;
    }
    case "link-code": {
      const instance = environment().instance;
      await instance.ensureOwnerSession();
      out(await instance.createMinecraftLinkCode());
      return 0;
    }
    case "bot":
      out(await botCommand(rest));
      return 0;
    case "uuid":
      out({ username: rest[0], offlineUuid: offlineUuid(rest[0] ?? "") });
      return 0;
    case "list":
      out(scenarioCatalog());
      return 0;
    case "lines":
      out(scenarioMatrix());
      return 0;
    case "matrix": {
      const request = matrixRequest({
        tier: flagText(flags, "tier"),
        only: flagText(flags, "only"),
        lines: flagText(flags, "lines"),
        failed: flagSet(flags, "failed"),
        continue: flagSet(flags, "continue"),
      });
      const capacity = { lanes: flagPositiveInteger(flags, "lanes") ?? null, memoryMb: flagPositiveInteger(flags, "memory") ?? null };
      if (flagSet(flags, "plan")) {
        out(await planMatrix(request, capacity, logger));
        return 0;
      }
      const report = await runMatrix(request, capacity, logger);
      out(report);
      return report.ok ? 0 : 1;
    }
    case "scenario": {
      if (rest.length === 0) throw new Error("usage: scenario <name...|all>");
      const topology = flagText(flags, "up");
      const autoUp = await suiteAutoUp(topology, upRequestFrom(flags), logger);
      const downAfter = flagSet(flags, "down");
      const interruption = new AbortController();
      const releaseSignals = downAfter ? interruptOnSignal(interruption, logger) : () => undefined;
      try {
        const summary = await runSuite(rest, { autoUp, downAfter, claim: flagSet(flags, "claim"), retryFailed: flagSet(flags, "retry-failed"), signal: interruption.signal }, logger);
        out(summary);
        const reason: unknown = interruption.signal.reason;
        if (reason instanceof SignalInterruption) return reason.exitCode;
        return summary.ok ? 0 : 1;
      } finally {
        releaseSignals();
      }
    }
    case "video": {
      const { recordVideos } = await import("./video/index");
      const interruption = new AbortController();
      const releaseSignals = interruptOnSignal(interruption, logger);
      try {
        out(await recordVideos(rest, interruption.signal, logger));
        return 0;
      } finally {
        releaseSignals();
      }
    }
    case "video-voices": {
      const { renderVoiceSamples } = await import("./video/voice-samples");
      const interruption = new AbortController();
      const releaseSignals = interruptOnSignal(interruption, logger);
      try {
        out(await renderVoiceSamples(interruption.signal, logger));
        return 0;
      } finally {
        releaseSignals();
      }
    }
    default:
      throw new Error(`unknown command '${command}' (run help)`);
  }
}

main(process.argv.slice(2))
  .then(exitAfterOutput)
  .catch((error: unknown) => {
    logger.error(errorDetail(error));
    process.exit(1);
  });
