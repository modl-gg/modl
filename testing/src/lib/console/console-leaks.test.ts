import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { type TestContext } from "node:test";
import { buildLeakIndex } from "./console-leaks";
import { storedZip } from "../stored-zip";
import { removePath } from "../util";

const CLASS_BYTES = Buffer.from("class");

function classJar(...packages: string[]): Buffer {
  return storedZip(packages.map((name) => ({ name: `${name.replaceAll(".", "/")}/Main.class`, data: CLASS_BYTES })));
}

function workFolder(t: TestContext): { cache: string; jar: (name: string, content: Buffer) => string } {
  const directory = mkdtempSync(join(tmpdir(), "modl-console-leaks-"));
  t.after(() => {
    removePath(directory);
  });
  return {
    cache: join(directory, "cache"),
    jar: (name, content) => {
      const file = join(directory, name);
      writeFileSync(file, content);
      return file;
    },
  };
}

function payload(...packages: string[]): Buffer {
  return storedZip([{ name: "lib/server.jar", data: classJar(...packages) }, { name: "index.txt", data: Buffer.from("index") }]);
}

const SERVER = storedZip([
  { name: "io/paper/Main.class", data: CLASS_BYTES },
  { name: "META-INF/libraries/shared.jar", data: classJar("org.shared") },
]);

await test("the index holds the packages of the payload that neither the plugin nor a server jar provides, read or cached", async (t) => {
  const { cache, jar } = workFolder(t);
  const plugin = jar("plugin.jar", classJar("gg.modl.plugin"));
  const archive = jar("payload.zip", payload("org.spring", "org.shared", "gg.modl.plugin", "io.paper"));
  const server = jar("server.jar", SERVER);
  const first = await buildLeakIndex(plugin, archive, [server], cache);
  const second = await buildLeakIndex(plugin, archive, [server], cache);
  assert.deepEqual([...first.packages], ["org.spring"]);
  assert.deepEqual([...second.packages], ["org.spring"]);
  assert.deepEqual(first.jars, { read: 3, cached: 0 });
  assert.deepEqual(second.jars, { read: 0, cached: 3 });
});

await test("the same content is read once under any path, and a jar whose content changed is read again", async (t) => {
  const { cache, jar } = workFolder(t);
  const plugin = jar("plugin.jar", classJar("gg.modl.plugin"));
  const archive = jar("payload.zip", payload("org.spring", "org.boot"));
  const first = await buildLeakIndex(plugin, archive, [jar("lane-one.jar", SERVER), jar("lane-two.jar", SERVER)], cache);
  assert.deepEqual(first.jars, { read: 3, cached: 0 });
  jar("plugin.jar", classJar("gg.modl.plugin", "org.boot"));
  const second = await buildLeakIndex(plugin, archive, [jar("lane-three.jar", SERVER)], cache);
  assert.deepEqual(second.jars, { read: 1, cached: 2 });
  assert.deepEqual([...second.packages], ["org.spring"]);
});

await test("a jar used both as the plugin and as a server jar keeps an entry for each use", async (t) => {
  const { cache, jar } = workFolder(t);
  const both = jar("both.jar", SERVER);
  const index = await buildLeakIndex(both, jar("payload.zip", payload("org.spring", "org.shared")), [both], cache);
  assert.deepEqual([...index.packages], ["org.spring"]);
  assert.deepEqual(index.jars, { read: 3, cached: 0 });
});

await test("an archive without packages of its own is refused", async (t) => {
  const { cache, jar } = workFolder(t);
  const plugin = jar("plugin.jar", classJar("gg.modl.plugin"));
  await assert.rejects(buildLeakIndex(plugin, jar("payload.zip", payload("gg.modl.plugin")), [], cache), /no server payload packages found/);
});
