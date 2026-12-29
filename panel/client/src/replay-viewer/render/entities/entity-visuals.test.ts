import test from 'node:test';
import assert from 'node:assert/strict';
import { MeshBasicMaterial } from 'three';
import { playerModel } from './entity-models.ts';
import { type EntityFrame, humanoidAnimator } from './entity-visuals.ts';
import { type BuiltModel, buildModel } from './model-parts.ts';

const RESTING: EntityFrame = {
  time: 0,
  pose: { x: 0, y: 0, z: 0, yaw: 0, pitch: 0, headYaw: 0, onGround: true, speed: 0, walkDistance: 0, riding: false },
  metadata: {},
  equipment: {},
  swing: null,
  offhandSwing: null,
  hurt: null,
  deathMs: null,
  sky: 15,
  block: 0,
  ageTicks: 0,
};

function animated(overrides: Partial<EntityFrame>): BuiltModel {
  const model = buildModel(playerModel(false), new MeshBasicMaterial(), 64, 64);
  humanoidAnimator(false)(model, { ...RESTING, ...overrides }, 0);
  return model;
}

function angles(model: BuiltModel, name: string): { readonly x: number; readonly y: number; readonly z: number } {
  const part = model.parts.get(name);
  assert.ok(part !== undefined, name);
  return { x: part.rotation.x, y: part.rotation.y, z: part.rotation.z };
}

function assertNear(actual: number, expected: number): void {
  assert.ok(Math.abs(actual - expected) < 1e-9, `${String(actual)} is not ${String(expected)}`);
}

void test('an offhand swing is the mirror image of a main hand swing', () => {
  const main = animated({ swing: 0.3 });
  const off = animated({ offhandSwing: 0.3 });
  for (const [swinging, mirrored] of [['right_arm', 'left_arm'], ['left_arm', 'right_arm'], ['body', 'body']] as const) {
    const expected = angles(main, swinging);
    const actual = angles(off, mirrored);
    assertNear(actual.x, expected.x);
    assertNear(actual.y, -expected.y);
    assertNear(actual.z, -expected.z);
  }
});

void test('the swinging arm rises and the other one only follows the body', () => {
  const twist = Math.sin(Math.sqrt(0.5) * Math.PI * 2) * 0.2;
  const off = animated({ offhandSwing: 0.5 });
  assert.ok(angles(off, 'left_arm').x < -0.3);
  assertNear(angles(off, 'right_arm').x, twist);
  const main = animated({ swing: 0.5 });
  assert.ok(angles(main, 'right_arm').x < -0.3);
  assertNear(angles(main, 'left_arm').x, twist);
});

void test('a rider sits with its legs forward, crouching or not', () => {
  for (const pose of ['standing', 'crouching'] as const) {
    const seated = animated({ pose: { ...RESTING.pose, riding: true }, metadata: { pose } });
    assertNear(angles(seated, 'right_leg').x, -1.4137);
    assertNear(angles(seated, 'left_leg').x, -1.4137);
    assertNear(angles(seated, 'right_leg').y, -angles(seated, 'left_leg').y);
    assertNear(angles(seated, 'right_arm').x, -Math.PI / 5);
    assert.equal(seated.parts.get('body')?.position.y, animated({}).parts.get('body')?.position.y);
  }
});
