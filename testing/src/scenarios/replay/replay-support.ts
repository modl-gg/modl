import type { TestBot } from "../../lib/bot/bot";
import { ConsoleCommands, ConsolePatterns, Endpoints, RECORD_EVERY_PLAYER, REPLAY_CAPTURE_FAILED, replayCaptured } from "../../lib/contract/contract";
import { HttpStatus, jsonArray, jsonField, jsonString } from "../../lib/panel/http";
import { openingTarget, openingTargetAtOrigin, parseReplay, printable, type ParsedReplay } from "./replay-file";
import type { ScenarioContext } from "../framework/framework";

export interface CapturedReplay {
  id: string;
  replayUrl: string;
  fileSize: number;
  file: Buffer;
  replay: ParsedReplay;
}

export async function captureReplay(t: ScenarioContext, bot: TestBot, options: { wanderMs?: number } = {}): Promise<CapturedReplay> {
  await bot.wander(options.wanderMs ?? 10_000);
  return captureReplayOf(t, bot.username);
}

export async function captureReplayOf(t: ScenarioContext, player: string): Promise<CapturedReplay> {
  const outcome = new RegExp(`${replayCaptured(player).source}|${REPLAY_CAPTURE_FAILED.source}`, "i");
  const result = await t.consoleExpect(ConsoleCommands.replayCapture(player), outcome, { timeoutMs: 90_000 });
  t.require(replayCaptured(player).test(result.matched ?? ""), `replay capture failed: ${String(result.matched)}`);
  const linkLine = await t.env.log(t.coreServer).waitFor(ConsolePatterns.replayLink, { since: result.since, timeoutMs: 15_000 });
  const id = ConsolePatterns.replayLink.exec(linkLine.text)?.[1];
  t.require(id, `no replay id in ${linkLine.text}`);
  const anonymous = await t.instance.anonymousSession().request(Endpoints.panelReplay(id), { auth: "none" });
  t.check("replay metadata needs a staff session", anonymous.status === HttpStatus.unauthorized, { status: anonymous.status });
  const metadata = await t.instance.apiWithCredentials(Endpoints.panelReplay(id));
  t.evidence("panel replay metadata", { status: metadata.status, body: metadata.json });
  t.require(metadata.status === HttpStatus.ok, `GET ${Endpoints.panelReplay(id)} returned ${String(metadata.status)}`);
  const replayUrl = jsonString(metadata.json, "replayUrl");
  t.require(replayUrl, "replay metadata has no replayUrl");
  t.check("the replay file is served by the panel route", replayUrl === Endpoints.panelReplayFile(id), replayUrl);
  const anonymousFile = await t.instance.anonymousSession().bytes(replayUrl);
  t.check("the replay file needs a staff session", anonymousFile.status === HttpStatus.unauthorized, { status: anonymousFile.status });
  const download = await t.instance.bytesWithCredentials(replayUrl);
  t.require(download.status === HttpStatus.ok && download.body.length > 0, `the replay file answered ${String(download.status)}`);
  t.check("the replay file is never cached", download.cacheControl.includes("no-store"), download.cacheControl);
  const replay = parseReplay(download.body);
  t.evidence("replay file", {
    url: replayUrl,
    bytes: download.body.length,
    version: replay.header.minecraftVersion,
    dimension: printable(replay.header.dimension),
    durationMs: replay.header.durationMs,
    sections: replay.sections.size,
    palette: replay.palette.length,
    keyframes: replay.keyframes.length,
    events: replay.events.length,
  });
  t.check("replay file is a complete version 5 replay", replay.end !== null, { frames: replay.frameCount });
  t.check("the replay opens with the target where it stands, not at the origin", !openingTargetAtOrigin(replay),
    printable(openingTarget(replay)));
  return { id, replayUrl, fileSize: Number(jsonField(metadata.json, "fileSize") ?? 0), file: download.body, replay };
}

const SETTINGS_APPLY_TIMEOUT_MS = 30_000;

export async function recordEveryPlayer(t: ScenarioContext, server: string): Promise<void> {
  await t.instance.updateReplaySettings(RECORD_EVERY_PLAYER);
  const features = await awaitFeatures(t, server, (reported) => jsonField(reported, "replaysActive") === true);
  t.require(jsonField(features, "replaysActive") === true, `${server} did not report replays active: ${JSON.stringify(features)}`);
}

export async function awaitFeatures(t: ScenarioContext, server: string, wanted: (features: unknown) => boolean): Promise<unknown> {
  const deadline = Date.now() + SETTINGS_APPLY_TIMEOUT_MS;
  let features: unknown = null;
  while (Date.now() < deadline) {
    const result = await t.instance.apiWithCredentials(Endpoints.connectedServers);
    t.require(result.status === HttpStatus.ok, `the connected servers list answered ${String(result.status)}`);
    const entry = jsonArray(result.json, "servers").find((candidate) => jsonString(candidate, "name")?.toLowerCase() === server.toLowerCase()
      && jsonField(candidate, "features") !== undefined);
    features = entry === undefined ? null : jsonField(entry, "features");
    if (features !== null && wanted(features)) return features;
    await t.sleep(1000);
  }
  return features;
}
