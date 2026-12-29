import assert from "node:assert/strict";
import test from "node:test";
import { PaperReloadRaceAnchors } from "./contract";
import { walkJar } from "../jar";
import { PAPER_LINES } from "../server/lines";

const BRIGADIER_DISPATCHER = "com/mojang/brigadier/CommandDispatcher.class";
const FRAME_CLASS_ENTRY = `${PaperReloadRaceAnchors.frameClass.replaceAll(".", "/")}.class`;

interface ServerClasses {
  brigadier: boolean;
  frameClass: Buffer | null;
}

async function serverClasses(jars: readonly string[]): Promise<ServerClasses> {
  const found: ServerClasses = { brigadier: false, frameClass: null };
  for (const jar of jars) {
    await walkJar(jar, {
      wants: (name) => name === BRIGADIER_DISPATCHER || name === FRAME_CLASS_ENTRY,
      visit: async (name, read) => {
        if (name === BRIGADIER_DISPATCHER) found.brigadier = true;
        else found.frameClass = await read();
      },
    });
  }
  return found;
}

const reloadingLines = Object.values(PAPER_LINES).filter((line) => line.paper.reloadRefusal === null);

for (const line of reloadingLines) {
  await test(`the reload race anchors are in ${line.paper.software} ${line.paper.version} (line ${line.name})`, async (t) => {
    const jars = line.paper.patchedJars();
    if (jars.length === 0) {
      t.skip(`${line.paper.software} ${line.paper.version} is not patched yet; boot the ${line.name} line once to check it`);
      return;
    }
    const classes = await serverClasses(jars);
    if (!classes.brigadier) return;
    assert.ok(classes.frameClass !== null, `${FRAME_CLASS_ENTRY} is gone; update PaperReloadRaceAnchors in src/lib/contract/contract.ts`);
    const constants = classes.frameClass.toString("latin1");
    assert.ok(constants.includes(PaperReloadRaceAnchors.threadName),
      `${PaperReloadRaceAnchors.frameClass} no longer names the thread '${PaperReloadRaceAnchors.threadName}'; update PaperReloadRaceAnchors`);
    assert.ok(constants.includes(PaperReloadRaceAnchors.frameMethodPrefix),
      `${PaperReloadRaceAnchors.frameClass} has no ${PaperReloadRaceAnchors.frameMethodPrefix}<n> method; update PaperReloadRaceAnchors`);
  });
}
