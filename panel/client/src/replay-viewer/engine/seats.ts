import { bareName } from '../format/ids.ts';
import { angleDelta } from './angles.ts';

const DEFAULT_ATTACHMENT = 1;
const BOAT_ATTACHMENT = 0.1875;
const RAFT_ATTACHMENT = 0.5;
const MINECART_ATTACHMENT = 0.1875;
const PLAYER_OFFSET = 0.6;
const UNDEAD_OFFSET = 0.7;

const PASSENGER_ATTACHMENTS: ReadonlyMap<string, number> = new Map([
  ['horse', 1.44], ['donkey', 1.11], ['mule', 1.21], ['skeleton_horse', 1.32], ['zombie_horse', 1.32],
  ['pig', 0.87], ['llama', 1.37], ['trader_llama', 1.37], ['spider', 0.77], ['strider', 1.7], ['camel', 2], ['ravager', 2.26], ['happy_ghast', 4],
  ['armor_stand', 1.975], ['player', 1.8],
  ['marker', 0], ['block_display', 0], ['item_display', 0], ['text_display', 0],
]);

const UNDEAD_RIDERS: ReadonlySet<string> = new Set([
  'zombie', 'husk', 'drowned', 'zombie_villager', 'zombified_piglin', 'piglin', 'piglin_brute', 'skeleton', 'stray', 'bogged', 'wither_skeleton',
]);

function attachmentOf(vehicle: string): number {
  if (vehicle === 'boat' || vehicle.endsWith('_boat')) return BOAT_ATTACHMENT;
  if (vehicle.endsWith('_raft')) return RAFT_ATTACHMENT;
  if (vehicle === 'minecart' || vehicle.endsWith('_minecart')) return MINECART_ATTACHMENT;
  return PASSENGER_ATTACHMENTS.get(vehicle) ?? DEFAULT_ATTACHMENT;
}

function ridingOffsetOf(rider: string): number {
  if (rider === 'player') return PLAYER_OFFSET;
  return UNDEAD_RIDERS.has(rider) ? UNDEAD_OFFSET : 0;
}

const LOOSE_SEATS: ReadonlySet<string> = new Set(['marker', 'block_display', 'item_display', 'text_display', 'interaction', 'area_effect_cloud']);
const MAX_RIDER_HEAD_TURN = 85;
const COMFORTABLE_HEAD_TURN = 50;
const RIDER_LEAN = 0.2;

function turnsItsRider(vehicle: string): boolean {
  return !LOOSE_SEATS.has(vehicle) && vehicle !== 'minecart' && !vehicle.endsWith('_minecart');
}

export function riderBodyYaw(vehicleType: string, vehicleYaw: number, bodyYaw: number, headYaw: number): number {
  if (!turnsItsRider(bareName(vehicleType))) return bodyYaw;
  const head = Math.max(-MAX_RIDER_HEAD_TURN, Math.min(MAX_RIDER_HEAD_TURN, angleDelta(vehicleYaw, headYaw)));
  return headYaw - head + (Math.abs(head) > COMFORTABLE_HEAD_TURN ? head * RIDER_LEAN : 0);
}

export function seatOffset(vehicleType: string, riderType: string): number {
  return attachmentOf(bareName(vehicleType)) - ridingOffsetOf(bareName(riderType));
}
