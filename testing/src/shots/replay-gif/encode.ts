import { mkdirSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { runProcess } from "../../lib/process";
import { HOST_FFMPEG } from "../../video/ffmpeg";
import { FPS } from "./film";

interface GifSize {
  readonly width: number;
  readonly fps: string;
  readonly colors: number;
}

const WEBP_QUALITY = 78;
const LARGEST_GIF_BYTES = 8_000_000;
const GIF_SIZES: readonly GifSize[] = [
  { width: 720, fps: "50/3", colors: 192 },
  { width: 640, fps: "50/3", colors: 128 },
  { width: 640, fps: "25/2", colors: 128 },
];
const ENCODE_TIMEOUT_MS = 900_000;

const WEBP_ENCODER = "img2webp";

export async function requireEncoders(): Promise<void> {
  await runProcess(HOST_FFMPEG, ["-version"]);
  await runProcess(WEBP_ENCODER, ["-version"]);
}

export async function toGif(framesDir: string, gif: string): Promise<void> {
  for (const size of GIF_SIZES) {
    await encodeGif(framesDir, gif, size);
    if (statSync(gif).size < LARGEST_GIF_BYTES) return;
  }
  throw new Error(`${gif} is still over ${String(LARGEST_GIF_BYTES)} bytes at the smallest size`);
}

async function encodeGif(framesDir: string, gif: string, { width, fps, colors }: GifSize): Promise<void> {
  const scale = `fps=${fps},scale=${String(width)}:-2:flags=area`;
  const palette = `palettegen=max_colors=${String(colors)}:stats_mode=diff`;
  const filter = `${scale},split[a][b];[a]${palette}[p];[b][p]paletteuse=dither=none:diff_mode=rectangle`;
  await runProcess(HOST_FFMPEG, ["-y", "-framerate", String(FPS), "-i", join(framesDir, "frame-%04d.png"), "-vf", filter, "-loop", "0", gif], { timeoutMs: ENCODE_TIMEOUT_MS });
}

export async function toWebp(framesDir: string, scaledDir: string, webp: string): Promise<void> {
  mkdirSync(scaledDir, { recursive: true });
  await runProcess(HOST_FFMPEG, ["-y", "-i", join(framesDir, "frame-%04d.png"), "-vf", "scale=iw/2:-2:flags=area", join(scaledDir, "frame-%04d.png")], { timeoutMs: ENCODE_TIMEOUT_MS });
  const scaled = readdirSync(scaledDir).filter((name) => name.endsWith(".png")).sort().map((name) => join(scaledDir, name));
  await runProcess(WEBP_ENCODER, ["-loop", "0", "-d", String(Math.round(1000 / FPS)), "-lossy", "-q", String(WEBP_QUALITY), "-m", "6", ...scaled, "-o", webp], { timeoutMs: ENCODE_TIMEOUT_MS });
}
