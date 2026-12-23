import { createHash } from "node:crypto";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { runDocker, runOneShot } from "../lib/docker";
import { createLogger } from "../lib/log";
import { HARNESS_ROOT, REPO_ROOT } from "../lib/paths";
import { errorMessage } from "../lib/util";
import { lengthPrefixed, opusPackets } from "./ogg-packets";

const log = createLogger("fixture:voice");
const OUTPUT_DIR = join(HARNESS_ROOT, "fixtures", "voice");
const PROBE_RESOURCE = join(REPO_ROOT, "backend", "src", "main", "resources", "gg", "modl", "backend", "transcription", "transcription-probe.opus");
const CHECKSUM_FILE = "SHA256SUMS";
const WORK_MOUNT = "/work";
const BUILD_TIMEOUT_MS = 600_000;
const RENDER_TIMEOUT_MS = 300_000;
const PROBE_SAMPLE = "probe";

const SAMPLES: readonly { name: string; speech: string | null }[] = [
  { name: PROBE_SAMPLE, speech: "modl voice test banana seven" },
  { name: "pangram", speech: "the quick brown fox jumps over the lazy dog" },
  { name: "pink-noise", speech: null },
];

const DOCKERFILE = [
  "FROM debian:bookworm-slim",
  "RUN apt-get update && apt-get install -y --no-install-recommends espeak-ng opus-tools sox && rm -rf /var/lib/apt/lists/*",
  "",
].join("\n");

function image(): string {
  return `modl-testing-voice:${createHash("sha256").update(DOCKERFILE).digest("hex").slice(0, 12)}`;
}

async function ensureImage(): Promise<string> {
  const name = image();
  const present = await runDocker(["image", "inspect", name], { allowFailure: true });
  if (present.code === 0) return name;
  log.info(`building ${name} (espeak-ng, opus-tools, and sox, once)`);
  await runDocker(["build", "-t", name, "-"], { input: DOCKERFILE, timeoutMs: BUILD_TIMEOUT_MS });
  return name;
}

function renderScript(): string {
  const lines = ["set -eu"];
  for (const sample of SAMPLES) {
    const source = `${WORK_MOUNT}/${sample.name}.source.wav`;
    const mono = `${WORK_MOUNT}/${sample.name}.wav`;
    if (sample.speech === null) lines.push(`sox -R -n -r 48000 -c 1 -b 16 ${mono} synth 30 pinknoise vol 0.3`);
    else {
      lines.push(`espeak-ng -v en-us -s 150 -w ${source} '${sample.speech}'`);
      lines.push(`sox -R ${source} -r 48000 -c 1 -b 16 ${mono}`);
    }
    lines.push(`opusenc --quiet --serial 1 --framesize 20 --bitrate 24 ${mono} ${WORK_MOUNT}/${sample.name}.opus`);
  }
  return lines.join("\n");
}

function sha256(bytes: Buffer): string {
  return createHash("sha256").update(bytes).digest("hex");
}

async function render(): Promise<void> {
  const name = await ensureImage();
  const work = mkdtempSync(join(tmpdir(), "modl-voice-"));
  try {
    await runOneShot({
      image: name,
      user: `${String(process.getuid?.() ?? 1000)}:${String(process.getgid?.() ?? 1000)}`,
      workdir: WORK_MOUNT,
      volumes: [`${work}:${WORK_MOUNT}`],
      command: ["sh", "-c", renderScript()],
      timeoutMs: RENDER_TIMEOUT_MS,
    });
    mkdirSync(OUTPUT_DIR, { recursive: true });
    const sums: string[] = [];
    for (const sample of SAMPLES) {
      const ogg = readFileSync(join(work, `${sample.name}.opus`));
      const packets = lengthPrefixed(opusPackets(ogg));
      writeFileSync(join(OUTPUT_DIR, `${sample.name}.opus`), ogg);
      writeFileSync(join(OUTPUT_DIR, `${sample.name}.packets`), packets);
      sums.push(`${sha256(ogg)}  ${sample.name}.opus`, `${sha256(packets)}  ${sample.name}.packets`);
      if (sample.name === PROBE_SAMPLE) writeFileSync(PROBE_RESOURCE, ogg);
    }
    writeFileSync(join(OUTPUT_DIR, CHECKSUM_FILE), `${sums.join("\n")}\n`);
    log.info(`wrote ${String(SAMPLES.length)} samples to ${OUTPUT_DIR} and ${PROBE_RESOURCE} (image ${name})`);
  } finally {
    rmSync(work, { recursive: true, force: true });
  }
}

try {
  await render();
} catch (error) {
  log.error(errorMessage(error));
  process.exitCode = 1;
}
