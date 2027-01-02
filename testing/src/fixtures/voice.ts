import { createHash } from "node:crypto";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { runDocker, runOneShot } from "../lib/docker/docker";
import { CACHE_DIR } from "../lib/paths";
import { createLogger } from "../lib/log";
import { errorMessage } from "../lib/util";
import { lengthPrefixed, opusPackets } from "./ogg-packets";
import { CHECKSUM_FILE, OUTPUT_DIR, PROBE_RESOURCE, PROBE_SAMPLE, SAMPLES } from "./voice-samples";

const log = createLogger("fixture:voice");
const WORK_MOUNT = "/work";
const BUILD_TIMEOUT_MS = 600_000;
const RENDER_TIMEOUT_MS = 300_000;

const BASE_IMAGE = "debian:bookworm-20261123-slim@sha256:e67eeead736ff7bbe258ef088bff683635c561b1fcfefad0806c1df4ab49ce0e";
const SNAPSHOT = "http://snapshot.debian.org/archive/debian/20261123T000000Z";
const PACKAGES = ["espeak-ng=1.51+dfsg-10+deb12u2", "opus-tools=0.2-1+b1", "sox=14.4.2+git20190427-3.5"];
const UPDATE_PROBE_FLAG = "--update-probe";

const DOCKERFILE = [
  `FROM ${BASE_IMAGE}`,
  `RUN rm -f /etc/apt/sources.list.d/debian.sources && echo 'deb [check-valid-until=no] ${SNAPSHOT} bookworm main' > /etc/apt/sources.list`
    + ` && apt-get update && apt-get install -y --no-install-recommends ${PACKAGES.join(" ")} && rm -rf /var/lib/apt/lists/*`,
  "",
].join("\n");

function image(): string {
  return `modl-testing-voice:${createHash("sha256").update(DOCKERFILE).digest("hex").slice(0, 12)}`;
}

async function ensureImage(): Promise<string> {
  const name = image();
  const present = await runDocker(["image", "inspect", name], { allowFailure: true });
  if (present.code === 0) return name;
  log.info(`building ${name} (once)`);
  await runDocker(["build", "-t", name, "-"], { input: DOCKERFILE, timeoutMs: BUILD_TIMEOUT_MS });
  return name;
}

function renderScript(): string {
  const lines = ["set -eu", `export HOME=${WORK_MOUNT}`];
  for (const sample of SAMPLES) {
    const spoken = `${WORK_MOUNT}/${sample.name}.source.wav`;
    const mono = `${WORK_MOUNT}/${sample.name}.wav`;
    if (sample.source.kind === "pink-noise") {
      lines.push(`sox -R -n -r 48000 -c 1 -b 16 ${mono} synth ${String(sample.source.seconds)} pinknoise vol 0.3`);
    } else {
      lines.push(`espeak-ng -v en-us -s 150 -w ${spoken} '${sample.source.phrase}'`);
      lines.push(`sox -R ${spoken} -r 48000 -c 1 -b 16 ${mono}`);
    }
  }
  return [
    ...lines,
    ...SAMPLES.map(({ name, encoding }) =>
      `opusenc --quiet --serial 1 --framesize 20 ${encoding} ${WORK_MOUNT}/${name}.wav ${WORK_MOUNT}/${name}.opus`),
  ].join("\n");
}

function sha256(bytes: Buffer): string {
  return createHash("sha256").update(bytes).digest("hex");
}

async function inWorkFolder(script: string, collect: (work: string) => void): Promise<string> {
  const name = await ensureImage();
  mkdirSync(CACHE_DIR, { recursive: true });
  const work = mkdtempSync(join(CACHE_DIR, "voice-render-"));
  try {
    await runOneShot({
      image: name,
      user: `${String(process.getuid?.() ?? 1000)}:${String(process.getgid?.() ?? 1000)}`,
      workdir: WORK_MOUNT,
      volumes: [`${work}:${WORK_MOUNT}`],
      command: ["sh", "-c", script],
      timeoutMs: RENDER_TIMEOUT_MS,
    });
    collect(work);
    return name;
  } finally {
    rmSync(work, { recursive: true, force: true });
  }
}

async function render(updateProbe: boolean): Promise<void> {
  const name = await inWorkFolder(renderScript(), (work) => {
    mkdirSync(OUTPUT_DIR, { recursive: true });
    const sums: string[] = [];
    for (const sample of SAMPLES) {
      const ogg = readFileSync(join(work, `${sample.name}.opus`));
      const packets = lengthPrefixed(opusPackets(ogg));
      writeFileSync(join(OUTPUT_DIR, `${sample.name}.opus`), ogg);
      writeFileSync(join(OUTPUT_DIR, `${sample.name}.packets`), packets);
      sums.push(`${sha256(ogg)}  ${sample.name}.opus`, `${sha256(packets)}  ${sample.name}.packets`);
      if (updateProbe && sample.name === PROBE_SAMPLE) writeFileSync(PROBE_RESOURCE, ogg);
    }
    writeFileSync(join(OUTPUT_DIR, CHECKSUM_FILE), `${sums.join("\n")}\n`);
  });
  log.info(`wrote ${String(SAMPLES.length)} samples to ${OUTPUT_DIR}${updateProbe ? ` and ${PROBE_RESOURCE}` : ""} (image ${name})`);
}

try {
  await render(process.argv.slice(2).includes(UPDATE_PROBE_FLAG));
} catch (error) {
  log.error(errorMessage(error));
  process.exitCode = 1;
}
