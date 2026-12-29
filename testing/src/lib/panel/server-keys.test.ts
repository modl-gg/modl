import assert from "node:assert/strict";
import { createServer, type IncomingHttpHeaders } from "node:http";
import test, { type TestContext } from "node:test";
import { serverKeyAccepted } from "./server-keys";

interface Panel {
  baseUrl: string;
  requests: { path: string; headers: IncomingHttpHeaders }[];
}

async function panelAnswering(t: TestContext, status: number): Promise<Panel> {
  const requests: Panel["requests"] = [];
  const server = createServer((request, response) => {
    requests.push({ path: request.url ?? "", headers: request.headers });
    response.writeHead(status).end();
  });
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  t.after(() => {
    server.closeAllConnections();
    server.close();
  });
  const address = server.address();
  if (address === null || typeof address === "string") throw new Error("the test panel has no port");
  return { baseUrl: `http://127.0.0.1:${String(address.port)}`, requests };
}

await test("a key is accepted when the panel knows it, whatever version the server runs", async (t) => {
  for (const status of [204, 409]) {
    const panel = await panelAnswering(t, status);
    assert.equal(await serverKeyAccepted(panel.baseUrl, "msk_known", "3.0.0"), true, String(status));
  }
});

await test("a revoked key is not accepted", async (t) => {
  const panel = await panelAnswering(t, 401);
  assert.equal(await serverKeyAccepted(panel.baseUrl, "msk_revoked", "3.0.0"), false);
});

await test("any other answer says nothing about the key", async (t) => {
  const panel = await panelAnswering(t, 500);
  await assert.rejects(serverKeyAccepted(panel.baseUrl, "msk_known", "3.0.0"), /HTTP 500/);
});

await test("the panel is asked with the key and the version of the installed plugin", async (t) => {
  const panel = await panelAnswering(t, 204);
  await serverKeyAccepted(panel.baseUrl, "msk_known", "2.9.1");
  assert.deepEqual(
    panel.requests.map(({ path, headers }) => ({ path, key: headers["x-api-key"], version: headers["x-modl-plugin-version"] })),
    [{ path: "/v2/minecraft/compatibility", key: "msk_known", version: "2.9.1" }],
  );
});
