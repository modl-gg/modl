import { createHash } from "node:crypto";
import type { Page } from "playwright-core";
import { storedZip } from "../../lib/stored-zip";

const META_ORIGIN = "https://piston-meta.mojang.com";
const DATA_ORIGIN = "https://piston-data.mojang.com";
const READABLE_BY_THE_PANEL = { "access-control-allow-origin": "*" } as const;
const BYTE_RANGE = /^bytes=(\d+)-(\d+)$/;

function sha1(bytes: Buffer): string {
  return createHash("sha1").update(bytes).digest("hex");
}

function requestedBytes(jar: Buffer, range: string | null): Buffer | null {
  const [, start, end] = BYTE_RANGE.exec(range ?? "") ?? [];
  return start === undefined || end === undefined ? null : jar.subarray(Number(start), Number(end) + 1);
}

export async function serveEmptyClientJar(page: Page, version: string): Promise<void> {
  const jar = storedZip([{ name: "assets/minecraft/lang/en_us.json", data: Buffer.from("{}") }]);
  const jarSha1 = sha1(jar);
  const jarUrl = `${DATA_ORIGIN}/v1/objects/${jarSha1}/client.jar`;
  const description = Buffer.from(JSON.stringify({ downloads: { client: { url: jarUrl, sha1: jarSha1, size: jar.length } } }));
  const descriptionUrl = `${META_ORIGIN}/v1/packages/${sha1(description)}/${version}.json`;
  await page.route(`${META_ORIGIN}/mc/game/version_manifest_v2.json`, async (route) =>
    route.fulfill({ headers: READABLE_BY_THE_PANEL, json: { versions: [{ id: version, url: descriptionUrl, sha1: sha1(description) }] } }));
  await page.route(descriptionUrl, async (route) => route.fulfill({ headers: READABLE_BY_THE_PANEL, contentType: "application/json", body: description }));
  await page.route(jarUrl, async (route) => {
    const body = requestedBytes(jar, await route.request().headerValue("range"));
    await route.fulfill(body === null ? { status: 416, headers: READABLE_BY_THE_PANEL } : { status: 206, headers: READABLE_BY_THE_PANEL, contentType: "application/octet-stream", body });
  });
}
