import test from 'node:test';
import assert from 'node:assert/strict';
import { legacyPlayerModel, playerModelFor } from './entity-models.ts';
import type { ModelDef, PartDef } from './model-parts.ts';

function partNames(model: ModelDef): Set<string> {
  const names = new Set<string>();
  const visit = (definition: PartDef): void => {
    names.add(definition.name);
    for (const child of definition.children ?? []) visit(child);
  };
  for (const definition of model.parts) visit(definition);
  return names;
}

function armWidth(model: ModelDef): number | undefined {
  return model.parts.find((definition) => definition.name === 'right_arm')?.cubes[0]?.size[0];
}

void test('a 64 high skin gets the layered player model with its second layer parts', () => {
  const names = partNames(playerModelFor(64, false));
  for (const name of ['jacket', 'right_sleeve', 'left_sleeve', 'right_pants', 'left_pants', 'hat']) assert.ok(names.has(name), name);
});

void test('a slim 64 high skin gets slim arms and a wide one gets wide arms', () => {
  assert.equal(armWidth(playerModelFor(64, true)), 3);
  assert.equal(armWidth(playerModelFor(64, false)), 4);
});

void test('a 32 high skin gets the legacy player model whatever the slim flag', () => {
  assert.deepEqual(playerModelFor(32, true), legacyPlayerModel());
  assert.deepEqual(playerModelFor(32, false), legacyPlayerModel());
  assert.ok(!partNames(playerModelFor(32, false)).has('jacket'));
});
