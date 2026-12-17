import { execInContainer, runDocker, runOneShot } from "./docker";
import { temurinJdk } from "./java-runtime";
import { hostUser } from "./settings";

const TEMURIN_JRE = /^eclipse-temurin:(\d+)-jre$/;
const G1_HEAP_USED = /garbage-first heap\s+total (?:reserved )?\d+K, (?:committed \d+K, )?used (\d+)K/;
const JCMD_TIMEOUT_MS = 120_000;

async function javaPid(container: string): Promise<number> {
  const script = "for p in /proc/[0-9]*; do if tr '\\0' ' ' < $p/cmdline 2>/dev/null | grep -q '^java '; then echo ${p#/proc/}; fi; done";
  const pids = (await execInContainer(container, ["/bin/sh", "-c", script])).stdout.split("\n").filter((line) => line !== "").map(Number);
  const [pid, ...others] = pids;
  if (pid === undefined || others.length > 0) throw new Error(`expected one Java process in ${container}, found ${String(pids.length)}`);
  return pid;
}

async function jdkImageFor(container: string): Promise<string> {
  const image = (await runDocker(["inspect", "--format", "{{.Config.Image}}", container], { timeoutMs: 30_000 })).stdout.trim();
  const feature = TEMURIN_JRE.exec(image)?.[1];
  if (feature === undefined) throw new Error(`${container} runs ${image}, which is not a Temurin JRE image`);
  return temurinJdk(Number(feature));
}

export function heapUsedMegabytes(heapInfo: string): number {
  const used = G1_HEAP_USED.exec(heapInfo)?.[1];
  if (used === undefined) throw new Error(`GC.heap_info has no G1 heap line: ${heapInfo.slice(0, 400)}`);
  return Math.round(Number(used) / 1024);
}

export async function liveHeapMegabytes(container: string): Promise<number> {
  const pid = String(await javaPid(container));
  const result = await runOneShot({
    image: await jdkImageFor(container),
    user: hostUser(),
    workdir: "/tmp",
    volumes: [],
    command: ["sh", "-c", `jcmd ${pid} GC.run >/dev/null && jcmd ${pid} GC.heap_info`],
    timeoutMs: JCMD_TIMEOUT_MS,
    processesOf: container,
  });
  return heapUsedMegabytes(result.stdout);
}
