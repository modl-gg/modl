import { isModLine, lineOf } from "../../lib/server/lines";
import type { UpOptions } from "../../lib/environment/state";
import { voiceReloadRefusal } from "../../lib/voice/hosts";
import type { ScenarioContext } from "./framework";

export function notOnMods(reason: string): (options: Pick<UpOptions, "line">) => string | null {
  return (options) => (isModLine(lineOf(options)) ? reason : null);
}

export function needsMenus(options: Pick<UpOptions, "line">): string | null {
  const missing = lineOf(options).paper.packetEventsMissing;
  return missing === null ? null : `${missing}, so modl answers with text instead of menus; menus-unavailable covers that`;
}

export function reloadUnsupported(options: Pick<UpOptions, "line" | "voice">): string | null {
  return lineOf(options).paper.reloadRefusal ?? voiceReloadRefusal(options);
}

export function serverReloads(t: ScenarioContext): boolean {
  const refusal = reloadUnsupported(t.env.state.options);
  if (refusal === null) return true;
  t.note(refusal);
  return false;
}
