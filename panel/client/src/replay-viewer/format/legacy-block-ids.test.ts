import test from 'node:test';
import assert from 'node:assert/strict';
import { stateKey } from './block-state.ts';
import { UNKNOWN_BLOCK, legacyBlockState } from './legacy-block-ids.ts';

const DECODED: readonly (readonly [id: number, meta: number, state: string])[] = [
  [23, 0, 'dispenser[facing=down,triggered=false]'],
  [158, 9, 'dropper[facing=up,triggered=true]'],
  [33, 1, 'piston[extended=false,facing=up]'],
  [29, 13, 'sticky_piston[extended=true,facing=east]'],
  [34, 9, 'piston_head[facing=up,short=false,type=sticky]'],
  [36, 0, 'moving_piston[]'],
  [218, 10, 'observer[facing=north,powered=true]'],
  [198, 4, 'end_rod[facing=west]'],
  [137, 3, 'command_block[conditional=false,facing=south]'],
  [210, 8, 'repeating_command_block[conditional=true,facing=down]'],
  [211, 5, 'chain_command_block[conditional=false,facing=east]'],
  [154, 0, 'hopper[enabled=true,facing=down]'],
  [154, 10, 'hopper[enabled=false,facing=north]'],
  [61, 4, 'furnace[facing=west,lit=false]'],
  [202, 4, 'purpur_pillar[axis=x]'],
  [216, 8, 'bone_block[axis=z]'],
  [96, 15, 'oak_trapdoor[facing=east,half=top,open=true,powered=false,waterlogged=false]'],
  [167, 1, 'iron_trapdoor[facing=south,half=bottom,open=false,powered=false,waterlogged=false]'],
  [107, 6, 'oak_fence_gate[facing=north,in_wall=false,open=true,powered=false]'],
  [66, 9, 'rail[shape=north_east]'],
  [27, 13, 'powered_rail[powered=true,shape=ascending_south]'],
  [28, 1, 'detector_rail[powered=false,shape=east_west]'],
  [69, 8, 'lever[face=ceiling,facing=west,powered=true]'],
  [69, 6, 'lever[face=floor,facing=west,powered=false]'],
  [77, 4, 'stone_button[face=wall,facing=north,powered=false]'],
  [143, 5, 'oak_button[face=floor,facing=north,powered=false]'],
  [144, 1, 'skeleton_skull[rotation=0]'],
  [144, 5, 'skeleton_wall_skull[facing=east]'],
  [176, 12, 'white_banner[rotation=12]'],
  [177, 3, 'white_wall_banner[facing=south]'],
  [150, 14, 'comparator[facing=north,mode=subtract,powered=true]'],
  [106, 9, 'vine[east=true,north=false,south=true,up=false,west=false]'],
  [120, 5, 'end_portal_frame[eye=true,facing=west]'],
  [127, 10, 'cocoa[age=2,facing=north]'],
  [131, 7, 'tripwire_hook[attached=true,facing=east,powered=false]'],
  [145, 9, 'damaged_anvil[facing=west]'],
  [217, 0, 'structure_void[]'],
  [255, 3, 'structure_block[mode=data]'],
];

void test('ids and metadata from before 1.13 keep their orientation and state', () => {
  for (const [id, meta, expected] of DECODED) assert.equal(stateKey(legacyBlockState((id << 4) | meta)), expected);
});

void test('an id no version used stays unknown', () => {
  assert.equal(legacyBlockState(254 << 4).name, UNKNOWN_BLOCK);
});
