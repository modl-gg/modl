import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import test from "node:test";
import { allAreas, fileAreas, isDocsOnly, isLockfile, mentionsShim, readAreaTable, shimMarker, type Area } from "./areas";
import { HARNESS_ROOT, REPO_ROOT } from "./paths";

const SCRIPT = join(REPO_ROOT, ".github", "scripts", "changed-areas.sh");
const MARKER_FIXTURE = join(REPO_ROOT, ".github", "compatibility-shim-markers.txt");
const FILES_READ_BY_BACKEND_TESTS = join(REPO_ROOT, "backend", "src", "test", "resources", "gg", "modl", "backend", "support", "repository-files.txt");
const FILES_READ_BY_PANEL_TESTS = join(REPO_ROOT, "panel", "test-support", "repository-files.txt");
const DOCS_ONLY_FILE = join(HARNESS_ROOT, "docs-only-paths.txt");

const SAMPLES: Readonly<Record<string, string>> = {
  "wiki/Home.md": "wiki",
  "wiki/Fabric.md": "wiki",
  "wiki/NeoForge-and-Forge.md": "wiki",
  "wiki/Requirements.md": "wiki",
  "listings/modrinth.md": "",
  "README.md": "",
  LICENSE: "build-logic harness image",
  "THIRD_PARTY_NOTICES.md": "build-logic harness image",
  "licenses/protobuf.txt": "build-logic harness image",
  "panel/package.json": "harness panel",
  "panel/client/src/App.tsx": "harness panel panel-source",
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
  "build.gradle.kts": "build-logic harness",
  "settings.gradle.kts": "build-logic harness sql",
  "gradle.properties": "build-logic harness sql",
  "lombok.config": "build-logic harness",
  gradlew: "build-logic harness",
  "gradlew.bat": "build-logic harness",
  "build-logic/src/main/kotlin/modl.java.gradle.kts": "build-logic harness",
  "gradle/wrapper/gradle-wrapper.properties": "build-logic harness",
  "gradle/gradle-daemon-jvm.properties": "build-logic harness sql",
  "releases/3.0.0.properties": "build-logic harness image",
  "releases/README.md": "compatibility-shims",
  "releases/rc9-compat.txt": "build-logic harness image",
  ".github/compatibility-shim-markers.txt": "build-logic harness",
  "backend/build.gradle.kts": "backend harness sql",
  "backend/src/test/resources/golden/acknowledgement-texts.txt": "backend harness panel sql",
  "backend/src/main/java/gg/modl/backend/auth/password/PasswordPolicy.java": "backend harness panel sql",
  "libs/replay-format/src/test/resources/fixtures/v5/1.21.modlreplay": "harness lib panel",
  "minecraft/core/build.gradle.kts": "harness minecraft",
  "libs/address-scope/build.gradle.kts": "harness lib",
  "libs/README.md": "harness java",
  "proto/proto/modl/v1/player.proto": "proto",
  Dockerfile: "backend harness image",
  ".dockerignore": "harness image",
  "docker-compose.yml": "backend harness image",
  "docker-compose.build.yml": "harness image",
  ".github/scripts/image-smoke.sh": "harness image",
  ".github/actions/setup-jdks/action.yml": "harness java sql",
  ".github/scripts/java-releases.sh": "harness java sql",
  ".github/actions/setup-gradle/action.yml": "harness java sql",
  ".github/scripts/gradle-downloads.sh": "harness java sql",
  ".github/scripts/test-databases.sh": "harness java sql",
  ".github/scripts/mod-loaders.sh": "harness java",
  ".github/scripts/redact-backend-logs.sh": "harness",
  ".github/scripts/proto-breaking.sh": "harness proto",
  ".github/scripts/previous-line-tag.sh": "harness java proto",
  ".github/scripts/selected-jobs.sh": "all harness",
  ".github/scripts/build-result.sh": "all harness",
  "backend/src/main/java/gg/modl/backend/BackendApplication.java": "backend harness sql",
  "backend/src/main/resources/db/migration/sqlite/V1__baseline.sql": "backend harness sql",
  "minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/en_US.yml": "harness minecraft",
  "libs/voice-recording/src/main/java/gg/modl/voice/recording/SpeakerRing.java": "harness lib",
  ".github/workflows/build.yml": "all",
  ".github/scripts/changed-areas.sh": "all harness",
  ".github/areas.txt": "all harness",
  ".github/workflows/release.yml": "harness java",
  "dev/server.sh": "harness java",
  "releases/beta7-compat.txt": "build-logic compatibility-shims harness image",
  "panel/client/src/legacy.ts": "compatibility-shims harness panel panel-source",
  "testing/src/plain.ts": "harness",
};

const CONTENTS: Readonly<Record<string, string>> = {
  "releases/beta7-compat.txt": "releases/README.md (so older readers still read the release)\n",
  "panel/client/src/legacy.ts": "readsBeta7Envelope();\n",
  "testing/src/plain.ts": "const plain = true;\n",
};

const CI_SELECTIONS: readonly (readonly [readonly string[], string])[] = [
  [["wiki/Home.md"], "java=false panel=false sql=false image=false harness=false wiki=true proto=false"],
  [["wiki/Fabric.md"], "java=false panel=false sql=false image=false harness=false wiki=true proto=false"],
  [["listings/modrinth.md", "README.md"], "java=false panel=false sql=false image=false harness=false wiki=false proto=false"],
  [["releases/README.md"], "java=true panel=false sql=false image=true harness=false wiki=false proto=false"],
  [["testing/src/plain.ts"], "java=false panel=false sql=false image=false harness=true wiki=false proto=false"],
  [["panel/package.json"], "java=false panel=true sql=false image=true harness=true wiki=false proto=false"],
  [["proto/proto/modl/v1/player.proto"], "java=true panel=true sql=false image=true harness=true wiki=false proto=true"],
  [["backend/build.gradle.kts"], "java=true panel=false sql=true image=true harness=true wiki=false proto=false"],
  [["minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/en_US.yml"], "java=true panel=false sql=false image=true harness=true wiki=false proto=false"],
  [["docker-compose.yml"], "java=true panel=false sql=false image=true harness=true wiki=false proto=false"],
  [["Dockerfile"], "java=true panel=false sql=false image=true harness=true wiki=false proto=false"],
  [[".github/actions/setup-jdks/action.yml"], "java=true panel=false sql=true image=true harness=true wiki=false proto=false"],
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

function ciSelection(headSha: string): { status: number | null; output: string } {
  const directory = mkdtempSync(join(tmpdir(), "modl-ci-"));
  try {
    const output = join(directory, "output");
    writeFileSync(output, "");
    const env = { PATH: process.env["PATH"] ?? "", GITHUB_OUTPUT: output, BASE_SHA: "HEAD", HEAD_SHA: headSha };
    const result = spawnSync("bash", [SCRIPT], { cwd: REPO_ROOT, encoding: "utf8", env });
    return { status: result.status, output: readFileSync(output, "utf8") };
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
}

await test("a commit that git cannot compare stops the area detection instead of selecting nothing", () => {
  const unchanged = ciSelection("HEAD");
  assert.equal(unchanged.status, 0);
  assert.match(unchanged.output, /^java=false$/m);
  const unreadable = ciSelection("f".repeat(40));
  assert.notEqual(unreadable.status, 0);
  assert.equal(unreadable.output, "");
});

await test("every line of the area table selects the harness check, except the documentation outside the wiki", () => {
  const harnessAreas: readonly Area[] = ["harness", "proto", "wiki", "all"];
  const table = readAreaTable(REPO_ROOT);
  const missing = [...table.paths.map((rule) => rule.glob), "a-new-file.txt"]
    .filter((path) => !fileAreas(path, table, REPO_ROOT).paths.some((area) => harnessAreas.includes(area)));
  assert.deepEqual(missing.sort(), ["README.md", "listings/*", "releases/README.md"]);
});

function listedFiles(list: string): string[] {
  const files = readFileSync(list, "utf8").split("\n").filter((line) => line !== "");
  assert.ok(files.length > 0, `${list} is empty`);
  return files;
}

await test("every repository file the backend tests read selects the Java build and its tests", () => {
  for (const file of listedFiles(FILES_READ_BY_BACKEND_TESTS)) assert.match(shellSelection(REPO_ROOT, [file]).ci, /^java=true /, file);
});

await test("every repository file or folder the panel tests read selects the panel job", () => {
  for (const file of listedFiles(FILES_READ_BY_PANEL_TESTS)) assert.match(shellSelection(REPO_ROOT, [file]).ci, / (?:panel|wiki)=true /, file);
});

await test("a mention counts apart from the path areas, so it never maps a file for verify", () => {
  const root = sampleRoot();
  try {
    const areas = fileAreas("panel/client/src/legacy.ts", readAreaTable(REPO_ROOT), root);
    assert.deepEqual(areas.mentions, ["compatibility-shims"]);
    assert.deepEqual(areas.paths, ["harness", "panel", "panel-source"]);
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
