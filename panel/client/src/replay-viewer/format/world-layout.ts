import {
  BIOME_CELL_X_STRIDE,
  BIOME_CELL_Y_STRIDE,
  BIOME_CELL_Z_STRIDE,
  BIOME_CELLS_PER_AXIS,
  MAX_COMPACT_STATE,
  MAX_SECTION_XZ,
  MAX_SECTION_Y,
  MAX_WORLD_BYTES,
  SECTION_BLOCK_X_STRIDE,
  SECTION_BLOCK_Y_STRIDE,
  SECTION_BLOCK_Z_STRIDE,
  SECTION_BLOCKS_PER_AXIS,
  SECTION_STATES,
} from './replay-limits.ts';
import { ReplayFormatError } from './replay-model.ts';

const OFFSET_XZ = MAX_SECTION_XZ + 1;
const OFFSET_Y = MAX_SECTION_Y + 1;
const XZ_BITS = OFFSET_XZ * 2;
const Y_BITS = OFFSET_Y * 2;

export const SECTION_VOLUME = SECTION_STATES;
const SECTION_SHIFT = 31 - Math.clz32(SECTION_BLOCKS_PER_AXIS);
const LOCAL_MASK = SECTION_BLOCKS_PER_AXIS - 1;

export type SectionStates = Uint16Array<ArrayBuffer> | Uint32Array<ArrayBuffer>;

export const SECTION_CENTER = SECTION_BLOCKS_PER_AXIS / 2;

export function sectionOf(coordinate: number): number {
  return coordinate >> SECTION_SHIFT;
}

export function sectionOrigin(section: number): number {
  return section * SECTION_BLOCKS_PER_AXIS;
}

function localOf(coordinate: number): number {
  return coordinate & LOCAL_MASK;
}

export function sectionInRange(sectionX: number, sectionY: number, sectionZ: number): boolean {
  return Number.isInteger(sectionX) && Number.isInteger(sectionY) && Number.isInteger(sectionZ)
    && Math.abs(sectionX) <= MAX_SECTION_XZ && Math.abs(sectionZ) <= MAX_SECTION_XZ && Math.abs(sectionY) <= MAX_SECTION_Y;
}

export function blockInRange(x: number, y: number, z: number): boolean {
  return sectionInRange(sectionOf(x), sectionOf(y), sectionOf(z));
}

export function sectionKey(sectionX: number, sectionY: number, sectionZ: number): number {
  return ((sectionX + OFFSET_XZ) * XZ_BITS + (sectionZ + OFFSET_XZ)) * Y_BITS + (sectionY + OFFSET_Y);
}

export function unpackSectionKey(key: number): [number, number, number] {
  const sectionY = (key % Y_BITS) - OFFSET_Y;
  const rest = Math.floor(key / Y_BITS);
  const sectionZ = (rest % XZ_BITS) - OFFSET_XZ;
  const sectionX = Math.floor(rest / XZ_BITS) - OFFSET_XZ;
  return [sectionX, sectionY, sectionZ];
}

export function blockIndex(localX: number, localY: number, localZ: number): number {
  return localY * SECTION_BLOCK_Y_STRIDE + localZ * SECTION_BLOCK_Z_STRIDE + localX * SECTION_BLOCK_X_STRIDE;
}

function blockLocal(index: number, stride: number): number {
  return Math.floor(index / stride) % SECTION_BLOCKS_PER_AXIS;
}

export function blockSectionKey(x: number, y: number, z: number): number {
  return sectionKey(sectionOf(x), sectionOf(y), sectionOf(z));
}

export function localIndex(x: number, y: number, z: number): number {
  return blockIndex(localOf(x), localOf(y), localOf(z));
}

const BLOCKS_PER_BIOME_CELL = SECTION_BLOCKS_PER_AXIS / BIOME_CELLS_PER_AXIS;

function biomeCellOf(coordinate: number): number {
  return Math.floor(localOf(coordinate) / BLOCKS_PER_BIOME_CELL);
}

export function biomeCell(x: number, y: number, z: number): number {
  return biomeCellOf(y) * BIOME_CELL_Y_STRIDE + biomeCellOf(z) * BIOME_CELL_Z_STRIDE + biomeCellOf(x) * BIOME_CELL_X_STRIDE;
}

export function nibble(array: Uint8Array, index: number): number {
  const byte = array[index >> 1] ?? 0;
  return (index & 1) === 0 ? byte & 0x0f : byte >> 4;
}

function needsWideStates(largestState: number): boolean {
  return largestState > MAX_COMPACT_STATE;
}

export function createStates(largestState: number): SectionStates {
  return needsWideStates(largestState) ? new Uint32Array(SECTION_VOLUME) : new Uint16Array(SECTION_VOLUME);
}

export function sectionBytes(largestState: number, skyLightBytes: number, blockLightBytes: number, biomeCells: number): number {
  const bytesPerState = needsWideStates(largestState) ? Uint32Array.BYTES_PER_ELEMENT : Uint16Array.BYTES_PER_ELEMENT;
  const statesBytes = largestState === 0 ? 0 : SECTION_VOLUME * bytesPerState;
  return statesBytes + skyLightBytes + blockLightBytes + biomeCells * Uint32Array.BYTES_PER_ELEMENT;
}

export function statesHolding(states: SectionStates | null, state: number): SectionStates {
  if (states === null) return createStates(state);
  if (!needsWideStates(state) || states instanceof Uint32Array) return states;
  return Uint32Array.from(states);
}

export function requireSection(x: number, y: number, z: number): void {
  if (!sectionInRange(x, y, z)) throw new ReplayFormatError('sectionOutsideWorld');
}

export function requireBlock(x: number, y: number, z: number): void {
  if (!blockInRange(x, y, z)) throw new ReplayFormatError('blockOutsideWorld');
}

export class SectionBudget {
  private spent = 0;

  charge(bytes: number): void {
    this.spent += bytes;
    if (this.spent > MAX_WORLD_BYTES) throw new ReplayFormatError('worldTooLarge');
  }
}

export type BlockVisitor<T> = (x: number, y: number, z: number, value: T) => void;

export function blockOrigin(sectionX: number, sectionY: number, sectionZ: number, index: number): [number, number, number] {
  return [
    sectionOrigin(sectionX) + blockLocal(index, SECTION_BLOCK_X_STRIDE),
    sectionOrigin(sectionY) + blockLocal(index, SECTION_BLOCK_Y_STRIDE),
    sectionOrigin(sectionZ) + blockLocal(index, SECTION_BLOCK_Z_STRIDE),
  ];
}

export class SparseBlockMap<T> {
  private readonly sections = new Map<number, Map<number, T>>();

  get(x: number, y: number, z: number): T | undefined {
    return this.sections.get(blockSectionKey(x, y, z))?.get(localIndex(x, y, z));
  }

  set(x: number, y: number, z: number, value: T): void {
    const key = blockSectionKey(x, y, z);
    let cells = this.sections.get(key);
    if (cells === undefined) {
      cells = new Map();
      this.sections.set(key, cells);
    }
    cells.set(localIndex(x, y, z), value);
  }

  delete(x: number, y: number, z: number): void {
    const key = blockSectionKey(x, y, z);
    const cells = this.sections.get(key);
    if (cells === undefined) return;
    cells.delete(localIndex(x, y, z));
    if (cells.size === 0) this.sections.delete(key);
  }

  forEach(visit: BlockVisitor<T>): void {
    for (const [key, cells] of this.sections) {
      const [sectionX, sectionY, sectionZ] = unpackSectionKey(key);
      for (const [index, value] of cells) {
        const [x, y, z] = blockOrigin(sectionX, sectionY, sectionZ, index);
        visit(x, y, z, value);
      }
    }
  }
}
