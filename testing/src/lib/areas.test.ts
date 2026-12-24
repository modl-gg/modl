import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import test from "node:test";
import { allAreas, fileAreas, isDocsOnly, isLockfile, mentionsShim, readAreaTable, shimMarker } from "./areas";
import { HARNESS_ROOT, REPO_ROOT } from "./paths";

const SCRIPT = join(REPO_ROOT, ".github", "scripts", "changed-areas.sh");
const MARKER_FIXTURE = join(REPO_ROOT, ".github", "compatibility-shim-markers.txt");
const DOCS_ONLY_FILE = join(HARNESS_ROOT, "docs-only-paths.txt");

const SAMPLES: Readonly<Record<string, string>> = {
  "wiki/Home.md": "harness wiki",
  "wiki/Fabric.md": "harness wiki",
  "wiki/NeoForge-and-Forge.md": "harness wiki",
  "wiki/Requirements.md": "harness wiki",
  "listings/modrinth.md": "",
  "README.md": "",
  LICENSE: "build-logic image",
  "THIRD_PARTY_NOTICES.md": "build-logic image",
  "licenses/protobuf.txt": "build-logic image",
  "panel/package.json": "panel",
  "panel/client/src/App.tsx": "panel panel-source",
  "package.json": "harness panel",
  "package-lock.json": "harness panel",
  "tsconfig.strict.json": "harness panel",
  "eslint.strict.mjs": "harness panel",
  "testing/src/cli.ts": "harness",
  "minecraft/platforms/fabric/targets.json": "harness minecraft",
  "minecraft/platforms/neoforge/targets.json": "harness minecraft",
  "minecraft/platforms/forge/targets.json": "harness minecraft",
  "minecraft/platforms/targets.schema.json": "harness minecraft",
  "gradle/libs.versions.toml": "build-logic harness sql",
  "libs/replay-format/src/test/resources/gg/modl/minecraft/replay/format/replay-limits.txt": "harness lib panel",
  "build.gradle.kts": "build-logic",
  "settings.gradle.kts": "build-logic sql",
  "gradle.properties": "build-logic sql",
  "lombok.config": "build-logic",
  gradlew: "build-logic",
  "gradlew.bat": "build-logic",
  "build-logic/src/main/kotlin/modl.java.gradle.kts": "build-logic",
  "gradle/wrapper/gradle-wrapper.properties": "build-logic",
  "gradle/gradle-daemon-jvm.properties": "build-logic sql",
  "releases/3.0.0.properties": "build-logic image",
  "releases/README.md": "compatibility-shims",
  "releases/rc9-compat.txt": "build-logic image",
  ".github/compatibility-shim-markers.txt": "build-logic harness",
  "backend/build.gradle.kts": "backend sql",
  "backend/src/test/resources/golden/acknowledgement-texts.txt": "backend harness panel sql",
  "minecraft/core/build.gradle.kts": "minecraft",
  "libs/address-scope/build.gradle.kts": "lib",
  "libs/README.md": "java",
  "proto/proto/modl/v1/player.proto": "proto",
  Dockerfile: "image",
  ".dockerignore": "image",
  "docker-compose.yml": "image",
  "docker-compose.build.yml": "image",
  ".github/scripts/image-smoke.sh": "image",
  ".github/actions/setup-jdks/action.yml": "java sql",
  ".github/scripts/java-releases.sh": "java sql",
  ".github/workflows/build.yml": "all",
  ".github/scripts/changed-areas.sh": "all harness",
  ".github/areas.txt": "all harness",
  ".github/workflows/release.yml": "java",
  "dev/server.sh": "java",
  "releases/beta7-compat.txt": "build-logic compatibility-shims image",
  "panel/client/src/legacy.ts": "compatibility-shims panel panel-source",
  "testing/src/plain.ts": "harness",
};

const CONTENTS: Readonly<Record<string, string>> = {
  "releases/beta7-compat.txt": "releases/README.md (so older readers still read the release)\n",
  "panel/client/src/legacy.ts": "readsBeta7Envelope();\n",
  "testing/src/plain.ts": "const plain = true;\n",
};

const CI_SELECTIONS: readonly (readonly [readonly string[], string])[] = [
  [["wiki/Home.md"], "java=false panel=false sql=false image=false harness=true wiki=true proto=false"],
  [["wiki/Fabric.md"], "java=false panel=false sql=false image=false harness=true wiki=true proto=false"],
  [["listings/modrinth.md", "README.md"], "java=false panel=false sql=false image=false harness=false wiki=false proto=false"],
  [["releases/README.md"], "java=true panel=false sql=false image=true harness=false wiki=false proto=false"],
  [["testing/src/plain.ts"], "java=false panel=false sql=false image=false harness=true wiki=false proto=false"],
  [["panel/package.json"], "java=false panel=true sql=false image=true harness=false wiki=false proto=false"],
  [["proto/proto/modl/v1/player.proto"], "java=true panel=true sql=false image=true harness=true wiki=false proto=true"],
  [["backend/build.gradle.kts"], "java=true panel=false sql=true image=true harness=false wiki=false proto=false"],
  [["Dockerfile"], "java=false panel=false sql=false image=true harness=false wiki=false proto=false"],
  [[".github/actions/setup-jdks/action.yml"], "java=true panel=false sql=true image=true harness=false wiki=false proto=false"],
  [["testing/src/plain.ts", "panel/client/src/legacy.ts"], "java=true panel=true sql=false image=true harness=true wiki=false proto=false"],
  [[".github/workflows/build.yml"], "java=true panel=true sql=true image=true harness=true wiki=true proto=true"],
];

interface ShellSelection {
  files: Map<string, string>;
  ci: string;
}

function sampleRoot(): string {
  const root = mkdtempSync(join(tmpdir(), "modl-areas-"));
  for (const [file, content] of Object.entries(CONTENTS)) {
    mkdirSync(join(root, dirname(file)), { recursive: true });
    writeFileSync(join(root, file), content);
  }
  return root;
}

function shellSelection(root: string, files: readonly string[]): ShellSelection {
  const output = execFileSync("bash", [SCRIPT, "--files", ...files], { cwd: root, encoding: "utf8", env: { PATH: process.env["PATH"] ?? "" } });
  const lines = output.trimEnd().split("\n");
  const ci = lines.pop() ?? "";
  const selected = new Map<string, string>();
  for (const line of lines) {
    const [file = "", areas = ""] = line.split("\t");
    selected.set(file, areas);
  }
  return { files: selected, ci };
}

await test("the shell and TypeScript readers of the area table select the same areas for every sample path", () => {
  const root = sampleRoot();
  try {
    const table = readAreaTable(REPO_ROOT);
    const shell = shellSelection(root, Object.keys(SAMPLES));
    for (const [file, expected] of Object.entries(SAMPLES)) {
      assert.equal(allAreas(fileAreas(file, table, root)).join(" "), expected, `TypeScript areas of ${file}`);
      assert.equal(shell.files.get(file), expected, `shell areas of ${file}`);
    }
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

await test("the CI areas follow from the table areas of the changed files", () => {
  const root = sampleRoot();
  try {
    for (const [files, expected] of CI_SELECTIONS) {
      assert.equal(shellSelection(root, files).ci, expected, files.join(", "));
    }
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

await test("a mention counts apart from the path areas, so it never maps a file for verify", () => {
  const root = sampleRoot();
  try {
    const areas = fileAreas("panel/client/src/legacy.ts", readAreaTable(REPO_ROOT), root);
    assert.deepEqual(areas.mentions, ["compatibility-shims"]);
    assert.deepEqual(areas.paths, ["panel", "panel-source"]);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

await test("a file a shim list names selects the shim check and is never docs-only, even once it is deleted", () => {
  const root = sampleRoot();
  try {
    const table = readAreaTable(REPO_ROOT);
    const areas = fileAreas("releases/README.md", table, root);
    assert.deepEqual(areas.paths, []);
    assert.deepEqual(areas.mentions, ["compatibility-shims"]);
    assert.equal(isDocsOnly("releases/README.md", table, root), false);
    assert.equal(isDocsOnly("listings/modrinth.md", table, root), true);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

interface MarkerSample {
  kind: string;
  sample: string;
}

function markerSamples(): { name: string; samples: MarkerSample[] } {
  const samples = readFileSync(MARKER_FIXTURE, "utf8")
    .split("\n")
    .filter((line) => line !== "")
    .map((line) => {
      const separator = line.indexOf(" ");
      return { kind: line.slice(0, separator), sample: line.slice(separator + 1) };
    });
  const name = samples.find((entry) => entry.kind === "marker")?.sample;
  assert.ok(name !== undefined, `${MARKER_FIXTURE} names no marker`);
  return { name, samples: samples.filter((entry) => entry.kind !== "marker") };
}

await test("a mention follows the shared marker samples: whole words or identifier parts, never inside a lockfile", () => {
  const { name, samples } = markerSamples();
  const marker = shimMarker(name);
  const root = mkdtempSync(join(tmpdir(), "modl-markers-"));
  try {
    for (const { kind, sample } of samples) {
      switch (kind) {
        case "match":
          assert.ok(marker.test(sample), `the marker of ${name} misses '${sample}'`);
          break;
        case "miss":
          assert.ok(!marker.test(sample), `the marker of ${name} finds '${sample}'`);
          break;
        case "lockfile":
        case "searched":
          mkdirSync(join(root, dirname(sample)), { recursive: true });
          writeFileSync(join(root, sample), `uses ${name}\n`);
          assert.equal(isLockfile(sample), kind === "lockfile", sample);
          assert.equal(mentionsShim(sample, name, root), kind === "searched", sample);
          break;
        default:
          assert.fail(`${MARKER_FIXTURE} has the unknown kind '${kind}'`);
      }
    }
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

await test("the shell reader holds the shared marker samples too", () => {
  const output = execFileSync("bash", [SCRIPT, "--self-test"], { encoding: "utf8", env: { PATH: process.env["PATH"] ?? "" } });
  assert.match(output, /marker samples .* hold/);
});

await test("docs-only-paths.txt lists exactly the path rules of the area table that select no area and that no shim list names", () => {
  const table = readAreaTable(REPO_ROOT);
  const listed = readFileSync(DOCS_ONLY_FILE, "utf8").split("\n").map((line) => line.trim()).filter((line) => line !== "" && !line.startsWith("!"));
  const docsOnly = table.paths.filter((rule) => rule.areas.length === 0 && isDocsOnly(rule.glob, table, REPO_ROOT)).map((rule) => rule.glob);
  assert.deepEqual([...listed].sort(), [...docsOnly].sort());
});
