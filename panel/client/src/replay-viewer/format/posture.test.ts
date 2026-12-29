import test from 'node:test';
import assert from 'node:assert/strict';
import { parseVersion } from './minecraft-version.ts';
import { eyeHeight, flagsOf, poseOf } from './posture.ts';
import type { EntityFlags, PoseName } from './replay-model.ts';

const flags = (set: Partial<EntityFlags>): EntityFlags => ({ ...flagsOf({}), ...set });

void test('a recorded pose wins over the flags, standing included', () => {
  assert.equal(poseOf({ pose: 'standing', flags: flags({ swimming: true, sneaking: true }) }), 'standing');
  assert.equal(poseOf({ pose: 'sleeping', flags: flags({ gliding: true }) }), 'sleeping');
});

void test('the flags decide when no pose was recorded', () => {
  assert.equal(poseOf({ flags: flags({ gliding: true, sneaking: true }) }), 'fall_flying');
  assert.equal(poseOf({ flags: flags({ swimming: true }) }), 'swimming');
  assert.equal(poseOf({ flags: flags({ sneaking: true }) }), 'crouching');
  assert.equal(poseOf({}), 'standing');
});

void test('every pose has the eye height of the game', () => {
  const heights: readonly (readonly [PoseName, number])[] = [
    ['standing', 1.62], ['fall_flying', 0.4], ['sleeping', 0.2], ['swimming', 0.4], ['spin_attack', 0.4],
    ['crouching', 1.27], ['long_jumping', 1.62], ['dying', 1.62], ['sitting', 1.62],
  ];
  for (const [pose, height] of heights) assert.equal(eyeHeight(pose, parseVersion('1.21.11')), height, pose);
});

void test('crouching was higher before 1.14', () => {
  assert.equal(eyeHeight('crouching', parseVersion('1.13.2')), 1.54);
  assert.equal(eyeHeight('crouching', parseVersion('1.14')), 1.27);
});
