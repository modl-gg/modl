import { create, fromBinary, toBinary } from "@bufbuild/protobuf";
import { SyncRequestSchema, SyncResponseSchema } from "@proto/modl/v1/sync_pb";
import { Endpoints } from "../../lib/contract/contract";
import { HttpStatus } from "../../lib/panel/http";
import { offlineUuid } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";

const PROBE_SERVER_NAME = "harness-notification-probe";
const ACKNOWLEDGED_TIMEOUT_MS = 8000;
const POLL_MS = 250;

async function pendingNotifications(t: ScenarioContext, uuid: string): Promise<string[]> {
  const request = create(SyncRequestSchema, { onlinePlayers: [{ uuid }], serverName: PROBE_SERVER_NAME });
  const result = await t.instance.apiWithCredentials(Endpoints.minecraftSyncV3, { method: "POST", auth: "api-key", protobuf: toBinary(SyncRequestSchema, request) });
  t.require(result.status === HttpStatus.ok, `the sync answered ${String(result.status)}: ${result.text.slice(0, 400)}`);
  const { data } = fromBinary(SyncResponseSchema, result.bytes);
  t.require(data, "the sync answered without data");
  t.require(data.inForce.some((entry) => entry.minecraftUuid === uuid), `the sync did not answer for ${uuid}`);
  return data.playerNotifications.filter((notification) => notification.targetPlayerUuid === uuid).map((notification) => notification.message);
}

export async function awaitNotificationsAcknowledged(t: ScenarioContext, onlinePlayer: string): Promise<void> {
  const uuid = offlineUuid(onlinePlayer);
  const deadline = Date.now() + ACKNOWLEDGED_TIMEOUT_MS;
  let pending = await pendingNotifications(t, uuid);
  while (pending.length > 0 && Date.now() < deadline) {
    await t.sleep(POLL_MS);
    pending = await pendingNotifications(t, uuid);
  }
  t.require(pending.length === 0, `modl still lists notifications for ${onlinePlayer} after ${String(ACKNOWLEDGED_TIMEOUT_MS)}ms: ${pending.join("; ")}`);
}
