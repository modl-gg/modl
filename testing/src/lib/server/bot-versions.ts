import mineflayer from "mineflayer";

export const VIA_BOT_VERSION: string = mineflayer.latestSupportedVersion;

export function botsNeedVia(minecraft: string): boolean {
  return !mineflayer.testedVersions.includes(minecraft);
}

export function botVersionFor(minecraft: string): string {
  return botsNeedVia(minecraft) ? VIA_BOT_VERSION : minecraft;
}

export function requireTestedBotVersion(version: string, line: string): void {
  if (mineflayer.testedVersions.includes(version)) return;
  throw new Error(
    `the ${line} line's bots would join as Minecraft ${version}, which Mineflayer does not list as tested (${mineflayer.testedVersions.join(", ")}); join through Via as ${VIA_BOT_VERSION} or update Mineflayer`,
  );
}
