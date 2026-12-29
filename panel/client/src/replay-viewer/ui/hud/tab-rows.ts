import type { ReplayPlayerInfo } from '../../engine/replay-player';
import { type SkinSource, skinKey } from '../../format/replay-model.ts';
import { sameList } from '../gui/same-list.ts';

export const ROW_HEIGHT = 9;
export const PADDING = 1;
export const COLUMN_GAP = 5;
const MAX_ROWS = 20;

export interface TabGrid {
  readonly columns: number;
  readonly perColumn: number;
  readonly width: number;
  readonly contentHeight: number;
  readonly visibleHeight: number;
}

export interface TabGridInput {
  readonly count: number;
  readonly entryWidth: number;
  readonly maxWidth: number;
  readonly maxHeight: number;
}

export function tabGrid({ count, entryWidth, maxWidth, maxHeight }: TabGridInput): TabGrid {
  const rowsThatFit = Math.max(1, Math.floor((maxHeight - PADDING * 2 + 1) / ROW_HEIGHT));
  const columnsThatFit = Math.max(1, Math.floor((maxWidth - PADDING * 2 + COLUMN_GAP) / (entryWidth + COLUMN_GAP)));
  const columns = Math.max(1, Math.min(columnsThatFit, Math.ceil(count / Math.min(MAX_ROWS, rowsThatFit))));
  const perColumn = Math.ceil(count / columns);
  const contentHeight = perColumn * ROW_HEIGHT - 1 + PADDING * 2;
  return {
    columns,
    perColumn,
    width: columns * entryWidth + (columns - 1) * COLUMN_GAP + PADDING * 2,
    contentHeight,
    visibleHeight: Math.min(contentHeight, maxHeight),
  };
}

export interface TabRow {
  readonly uuid: string;
  readonly name: string;
  readonly entityId: number | null;
  readonly present: boolean;
  readonly score: string;
  readonly skin: SkinSource | null;
  readonly slim: boolean;
}

function scoreOf(player: ReplayPlayerInfo): string {
  return player.health === null ? '' : String(Math.ceil(player.health));
}

function byListOrder(left: ReplayPlayerInfo, right: ReplayPlayerInfo): number {
  if (left.isTarget !== right.isTarget) return left.isTarget ? -1 : 1;
  if (left.present !== right.present) return left.present ? -1 : 1;
  return left.name.localeCompare(right.name);
}

export function tabRows(players: readonly ReplayPlayerInfo[]): TabRow[] {
  return [...players].sort(byListOrder).map((player) => ({
    uuid: player.uuid,
    name: player.name,
    entityId: player.entityId >= 0 ? player.entityId : null,
    present: player.present,
    score: scoreOf(player),
    skin: player.skin,
    slim: player.slim,
  }));
}

function sameRow(left: TabRow, right: TabRow): boolean {
  return left.uuid === right.uuid
    && left.name === right.name
    && left.entityId === right.entityId
    && left.present === right.present
    && left.score === right.score
    && skinKey(left.skin) === skinKey(right.skin)
    && left.slim === right.slim;
}

export function sameTabRows(left: readonly TabRow[], right: readonly TabRow[]): boolean {
  return sameList(left, right, sameRow);
}
