import { mkdirSync, rmSync } from "node:fs";
import { join } from "node:path";
import { entryTarget, type BotPool } from "../../lib/bot/pool";
import { uncancelled } from "../../lib/cancellation";
import { Endpoints } from "../../lib/contract/contract";
import { PATIENT, PRESSING } from "../../lib/duel/style";
import { Environment } from "../../lib/environment/environment";
import { down, requireNoEnvironment, up } from "../../lib/environment/lifecycle";
import { upOptions } from "../../lib/environment/up-request";
import type { Logger } from "../../lib/log";
import { HttpStatus } from "../../lib/panel/http";
import { parseReplay } from "../../scenarios/replay/replay-file";
import { REVIEW_DIR } from "../paths";
import { duel, type Duelist } from "./duel";
import { requireEncoders, toGif, toWebp } from "./encode";
import { film, requireBrowser } from "./film";
import { mojangIdentities, realPlayers } from "./identity";
import { sceneWorthFilming, type Scene } from "./scene";
import { prepareStage } from "./stage";
import { fighterTracks, type FighterTrack } from "./track";

const LINE = "1.21";
const PRESSING_PLAYER = "byteful";
const PATIENT_PLAYER = "tigerbong";
const DUELS_PER_TAKE = 10;

async function replayTracks(environment: Environment, replayId: string): Promise<FighterTrack[]> {
  const file = await environment.instance.bytesWithCredentials(Endpoints.panelReplayFile(replayId));
  if (file.status !== HttpStatus.ok) throw new Error(`the replay file answered HTTP ${String(file.status)}`);
  return fighterTracks(parseReplay(file.body));
}

async function filmTake(environment: Environment, replayId: string, target: string, tracks: readonly FighterTrack[], scene: Scene, take: string): Promise<string[]> {
  const framesDir = `${take}-frames`;
  const scaledDir = `${take}-scaled`;
  const files = { gif: `${take}.gif`, webp: `${take}.webp` };
  mkdirSync(framesDir, { recursive: true });
  await film({ environment, replayId, target, tracks, scene, framesDir });
  await toGif(framesDir, files.gif);
  await toWebp(framesDir, scaledDir, files.webp);
  for (const finished of [framesDir, scaledDir]) rmSync(finished, { recursive: true });
  return [files.gif, files.webp];
}

async function recordTakes(environment: Environment, players: BotPool, takes: number, logger: Logger): Promise<string[]> {
  const workDir = join(REVIEW_DIR, "replay-gif", new Date().toISOString().replaceAll(/[:.]/g, "-"));
  const files: string[] = [];
  for (let attempt = 1, take = 1; take <= takes; attempt++) {
    if (attempt > takes * DUELS_PER_TAKE) throw new Error(`only ${String(take - 1)} of ${String(attempt - 1)} duels were worth filming, the takes are in ${workDir}`);
    const duelists: readonly [Duelist, Duelist] = [
      { bot: await players.join(PRESSING_PLAYER), style: PRESSING },
      { bot: await players.join(PATIENT_PLAYER), style: PATIENT },
    ];
    const result = await duel(environment, environment.state.coreServer, duelists, Math.random);
    const tracks = result === null ? [] : await replayTracks(environment, result.replayId);
    const scene = sceneWorthFilming(tracks);
    logger.info(`duel ${String(attempt)}: ${scene === null ? "not worth filming" : `filming take ${String(take)}`}`);
    if (result === null || scene === null) continue;
    files.push(...(await filmTake(environment, result.replayId, result.winner, tracks, scene, join(workDir, `replay-duel-${String(take)}`))));
    take++;
  }
  return files;
}

export async function recordReplayTakes(takes: number, logger: Logger): Promise<readonly string[]> {
  requireNoEnvironment("the replay takes boot their own server and tear it down");
  await requireEncoders();
  await requireBrowser();
  const identities = await mojangIdentities([PRESSING_PLAYER, PATIENT_PLAYER]);
  try {
    await up(upOptions({ topology: "standalone", line: LINE, fresh: true }), logger);
    const environment = Environment.current(logger);
    logger.info("regenerating the world as normal terrain");
    await prepareStage(environment, environment.state.coreServer);
    const players = realPlayers(identities, entryTarget(environment.state), logger);
    try {
      return await recordTakes(environment, players, takes, logger);
    } finally {
      players.quitAll();
    }
  } finally {
    const report = await uncancelled(async () => down({ keepData: false }, logger));
    if (!report.clean) logger.warn(`the replay takes left resources behind: ${JSON.stringify(report.leftovers)}`);
  }
}
