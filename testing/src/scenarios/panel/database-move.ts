import { DatabaseMoveEndpoints, DatabaseMoveEnums, DatabaseMoveMessages, PlayerNotices, UpdateMessages } from "../../lib/contract/contract";
import { jsonField, jsonObject, jsonString } from "../../lib/panel/http";
import { PostgresSidecar, type PostgresConnection } from "../../lib/docker/postgres-sidecar";
import { errorMessage } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectJoinRefused } from "../join-support";
import { expectOk, ownerSession } from "../session-support";
import { expectDataIntact, expectSessionKept, seedBan, UPDATE_TIMEOUT_MS } from "../update/update-support";

export const MOVE_TIMEOUT_MS = 600_000;
export const PULL_TIMEOUT_MS = 660_000;
export const SIDECAR_TIMEOUT_MS = 180_000;
const STEP_OPTIONS = { timeoutMs: MOVE_TIMEOUT_MS } as const;
export const CLEANUP_OPTIONS = { timeoutMs: 2 * MOVE_TIMEOUT_MS, allowConsoleErrors: true } as const;
const DATABASE_REQUEST_MS = 120_000;
const MORE_ROUND_TRIPS = 4;
const FRESH_REMEDY = "rerun up standalone with --fresh before the next scenario";
const MOVE_ENDED = new RegExp(`${DatabaseMoveMessages.adopted.source}|${DatabaseMoveMessages.stopped.source}`);
const COPY_ENDED = new RegExp(`${DatabaseMoveMessages.restartsOnto.source}|${DatabaseMoveMessages.stopped.source}`);

type Connection = Readonly<Record<string, string | number | boolean>>;

export function postgresConnection(postgres: PostgresConnection): Connection {
  return { kind: DatabaseMoveEnums.postgresql, ...postgres, tls: false };
}

const BUILT_IN: Connection = { kind: DatabaseMoveEnums.sqlite };

async function currentKind(t: ScenarioContext): Promise<string> {
  const settings = (await expectOk(t, "GET", DatabaseMoveEndpoints.settings, undefined, DATABASE_REQUEST_MS)).json;
  const kind = jsonString(jsonObject(settings, "current"), "kind");
  t.require(kind !== null, `GET ${DatabaseMoveEndpoints.settings} names no current database: ${JSON.stringify(settings).slice(0, 400)}`);
  return kind;
}

async function awaitRunningConsole(t: ScenarioContext, pattern: RegExp, since: string): Promise<string> {
  const { text } = await t.env.log(t.coreServer).waitFor(pattern, { since, timeoutMs: UPDATE_TIMEOUT_MS, requireRunning: true });
  t.evidence(pattern.source, text);
  return text;
}

export async function moveTo(t: ScenarioContext, connection: Connection, target: string): Promise<void> {
  const host = t.coreServer;
  const since = await t.env.log(host).mark();
  const tested = (await expectOk(t, "POST", DatabaseMoveEndpoints.test, { connection }, DATABASE_REQUEST_MS)).json;
  t.evidence("test", tested);
  t.check(`Test accepts ${target}`, jsonField(tested, "ok") === true, tested);
  const started = (await expectOk(t, "POST", DatabaseMoveEndpoints.move, { connection }, DATABASE_REQUEST_MS)).json;
  t.check("the built-in panel restarts by itself", jsonString(started, "restartMode") === DatabaseMoveEnums.restartInPlace, started);
  const copied = await awaitRunningConsole(t, COPY_ENDED, since);
  t.require(!DatabaseMoveMessages.stopped.test(copied), `the move stopped: ${copied}`);
  await awaitRunningConsole(t, DatabaseMoveMessages.restartingPanel, since);
  await awaitRunningConsole(t, UpdateMessages.restarted, since);
  await awaitRunningConsole(t, DatabaseMoveMessages.adopted, since);
  const stopped = await t.env.log(host).find(DatabaseMoveMessages.stopped, since);
  t.check("the move did not stop", stopped.length === 0, stopped.map((line) => line.text));
}

async function reportedKind(t: ScenarioContext): Promise<string> {
  await t.instance.ensureOwnerSession();
  return currentKind(t);
}

async function moveBackInPanel(t: ScenarioContext): Promise<void> {
  const host = t.coreServer;
  const since = await t.env.log(host).mark();
  await expectOk(t, "POST", DatabaseMoveEndpoints.move, { connection: BUILT_IN }, DATABASE_REQUEST_MS);
  const ended = await awaitRunningConsole(t, MOVE_ENDED, since);
  t.require(DatabaseMoveMessages.adopted.test(ended), `the move back stopped: ${ended}`);
}

async function kindAfterARestart(t: ScenarioContext, unreadable: unknown): Promise<string> {
  t.note(`reading the current database failed: ${errorMessage(unreadable)}`);
  t.evidence("restart", await t.restart(t.coreServer));
  return reportedKind(t);
}

async function returnToBuiltIn(t: ScenarioContext, kind: string): Promise<void> {
  if (kind === DatabaseMoveEnums.sqlite) return;
  await moveBackInPanel(t);
  const now = await reportedKind(t);
  t.require(now === DatabaseMoveEnums.sqlite, `it reports ${now}`);
}

export async function leaveOnBuiltIn(t: ScenarioContext): Promise<void> {
  const died: string[] = [];
  try {
    const kind = await reportedKind(t).catch(async (unreadable: unknown) => {
      died.push(...(await t.env.diedServers()));
      return kindAfterARestart(t, unreadable);
    });
    await returnToBuiltIn(t, kind);
  } catch (error) {
    t.fail([`the panel did not return to the built-in database: ${errorMessage(error)}`, ...died, FRESH_REMEDY].join("; "));
  }
  died.push(...(await t.env.diedServers()));
  t.require(died.length === 0, `a server died: ${died.join("; ")}`);
}

export const databaseMove = defineScenario({
  name: "database-move",
  description: "Settings > System > Storage > Database moves the built-in SQLite database to PostgreSQL and back, restarting only the built-in panel",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    try {
      await t.step("the PostgreSQL image is present", async () => PostgresSidecar.pull(), { timeoutMs: PULL_TIMEOUT_MS });
      const postgres = await t.step("a PostgreSQL server starts beside the panel", async () => PostgresSidecar.start(t.env.state.project), {
        timeoutMs: SIDECAR_TIMEOUT_MS,
      });
      await t.step("the owner is signed in", async () => {
        await ownerSession(t);
        t.check("the panel starts on the built-in database", (await currentKind(t)) === DatabaseMoveEnums.sqlite);
      });
      const banned = await t.step("a ban is written before the move", async () => seedBan(t));
      const online = await t.step("a player is online", async () => t.bot(t.playerName("Stay")));

      await t.step(
        "Move copies everything to PostgreSQL and restarts the built-in panel on it",
        async () => {
          await moveTo(t, postgresConnection(postgres.connection), "PostgreSQL");
          t.check("the panel now uses PostgreSQL", (await currentKind(t)) === DatabaseMoveEnums.postgresql);
          t.check("PostgreSQL holds modl's tables", (await postgres.modlTables()) > 0);
          t.check("the player stayed online", online.connected);
        },
        STEP_OPTIONS,
      );

      const bannedOnPostgres = await t.step(
        "the data and the session moved with it",
        async () => {
          await expectSessionKept(t);
          await expectDataIntact(t, banned);
          return seedBan(t);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "Move returns to the built-in database with what was written on PostgreSQL",
        async () => {
          await moveTo(t, BUILT_IN, "the built-in database");
          t.check("the panel uses the built-in database again", (await currentKind(t)) === DatabaseMoveEnums.sqlite);
          await expectSessionKept(t);
          await expectJoinRefused(t, banned, PlayerNotices.banned);
          await expectDataIntact(t, bannedOnPostgres);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "restarting the built-in panel again and again never uses up the server's memory",
        async () => {
          for (let trip = 1; trip <= MORE_ROUND_TRIPS; trip += 1) {
            await PostgresSidecar.stop(t.env.state.project);
            const next = await PostgresSidecar.start(t.env.state.project);
            await moveTo(t, postgresConnection(next.connection), "PostgreSQL");
            await moveTo(t, BUILT_IN, "the built-in database");
            t.evidence(`memory after ${String(trip)} more round trips`, await t.env.usedMemory());
          }
          const died = await t.env.diedServers();
          t.check("the server was never killed for memory", died.length === 0, died);
          t.check("the player stayed online through every restart", online.connected);
        },
        STEP_OPTIONS,
      );
    } finally {
      try {
        await t.step("the panel is left on the built-in database", async () => leaveOnBuiltIn(t), CLEANUP_OPTIONS);
      } finally {
        await PostgresSidecar.stop(t.env.state.project);
      }
    }
  },
});
