import { existsSync, readFileSync, writeFileSync } from "node:fs";
import type { Page } from "playwright-core";
import { z } from "zod";
import { launchChromium } from "../video/studio/chromium";

const STRONG_DELTA = 24;
const FAINT_DELTA = 3;
export const FAINT_SHARE = 0.0005;

const DIFF_SOURCE = `async (before, after, strongDelta, faintDelta) => {
  const load = async (src) => { const image = new Image(); image.src = src; await image.decode(); return image; };
  const [left, right] = await Promise.all([load(before), load(after)]);
  const width = Math.max(left.width, right.width);
  const height = Math.max(left.height, right.height);
  const pixels = (image) => {
    const canvas = document.createElement("canvas");
    canvas.width = width;
    canvas.height = height;
    const context = canvas.getContext("2d");
    context.drawImage(image, 0, 0);
    return context.getImageData(0, 0, width, height);
  };
  const a = pixels(left).data;
  const bImage = pixels(right);
  const b = bImage.data;
  const out = new ImageData(width, height);
  let strong = 0;
  let faint = 0;
  for (let index = 0; index < a.length; index += 4) {
    const delta = Math.max(Math.abs(a[index] - b[index]), Math.abs(a[index + 1] - b[index + 1]), Math.abs(a[index + 2] - b[index + 2]), Math.abs(a[index + 3] - b[index + 3]));
    if (delta > strongDelta) {
      strong += 1;
      out.data[index] = 255; out.data[index + 1] = 0; out.data[index + 2] = 200; out.data[index + 3] = 255;
    } else if (delta > faintDelta) {
      faint += 1;
      out.data[index] = 0; out.data[index + 1] = 150; out.data[index + 2] = 255; out.data[index + 3] = 255;
    } else {
      const gray = (b[index] * 0.3 + b[index + 1] * 0.59 + b[index + 2] * 0.11) * 0.35 + 140;
      out.data[index] = gray; out.data[index + 1] = gray; out.data[index + 2] = gray; out.data[index + 3] = 255;
    }
  }
  if (strong + faint === 0) return { strong, faint, total: width * height, diff: null };
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  canvas.getContext("2d").putImageData(out, 0, 0);
  return { strong, faint, total: width * height, diff: canvas.toDataURL("image/png") };
}`;

const DIFF_RESULT = z.object({ strong: z.number(), faint: z.number(), total: z.number(), diff: z.string().nullable() });

export interface PixelCounts {
  strong: number;
  faint: number;
  total: number;
}

export function pictureChanged({ strong, faint, total }: PixelCounts): boolean {
  return strong > 0 || faint > total * FAINT_SHARE;
}

export interface Comparison {
  changedPixels: number;
  ratio: number;
}

function dataUrl(picture: Buffer): string {
  return `data:image/png;base64,${picture.toString("base64")}`;
}

export class ImageComparer {
  private readonly page: Page;
  private readonly closeBrowser: () => Promise<void>;

  private constructor(page: Page, closeBrowser: () => Promise<void>) {
    this.page = page;
    this.closeBrowser = closeBrowser;
  }

  static async open(): Promise<ImageComparer> {
    const browser = await launchChromium();
    const page = await browser.newPage();
    return new ImageComparer(page, async () => browser.close());
  }

  async compare(baseline: string, current: string, diffFile: string): Promise<Comparison> {
    if (!existsSync(baseline)) return { changedPixels: Number.POSITIVE_INFINITY, ratio: 1 };
    const result = await this.difference(readFileSync(baseline), readFileSync(current));
    if (!pictureChanged(result)) return { changedPixels: 0, ratio: 0 };
    if (result.diff !== null) writeFileSync(diffFile, Buffer.from(result.diff.replace(/^data:image\/png;base64,/, ""), "base64"));
    const changedPixels = result.strong + result.faint;
    return { changedPixels, ratio: changedPixels / result.total };
  }

  async looksSame(before: Buffer, after: Buffer): Promise<boolean> {
    return (await this.difference(before, after)).strong === 0;
  }

  async close(): Promise<void> {
    await this.closeBrowser();
  }

  private async difference(before: Buffer, after: Buffer): Promise<z.infer<typeof DIFF_RESULT>> {
    if (before.equals(after)) return { strong: 0, faint: 0, total: 0, diff: null };
    const raw: unknown = await this.page.evaluate(`(${DIFF_SOURCE})(${JSON.stringify(dataUrl(before))}, ${JSON.stringify(dataUrl(after))}, ${String(STRONG_DELTA)}, ${String(FAINT_DELTA)})`);
    return DIFF_RESULT.parse(raw);
  }
}
