import { create, fromBinary, toBinary } from "@bufbuild/protobuf";
import {
  PlayerDisconnectRequestSchema,
  PlayerJoinResponseSchema,
  PlayerLoginRequestSchema,
  type PlayerJoinResponse,
} from "@proto/modl/v1/player_pb";

export interface PlayerLogin {
  uuid: string;
  name: string;
  ip?: string;
  skinHash?: string;
  serverName?: string;
}

export function encodeLogin(login: PlayerLogin): Uint8Array {
  return toBinary(PlayerLoginRequestSchema, create(PlayerLoginRequestSchema, {
    minecraftUuid: login.uuid,
    username: login.name,
    ipAddress: login.ip,
    skinHash: login.skinHash,
    serverName: login.serverName,
  }));
}

export function encodeDisconnect(uuid: string, sessionStartedAt: bigint | undefined): Uint8Array {
  return toBinary(PlayerDisconnectRequestSchema, create(PlayerDisconnectRequestSchema, {
    minecraftUuid: uuid,
    sessionStartedAt,
  }));
}

export function decodeJoin(body: Uint8Array): PlayerJoinResponse {
  return fromBinary(PlayerJoinResponseSchema, body);
}
