import test from 'node:test';
import assert from 'node:assert/strict';
import { isBeneficialEffect } from './game-text.ts';

const effect = (name: string) => ({ effect: name, amplifier: 0 });

await test('every helpful effect sits in the beneficial row, with or without a namespace', () => {
  for (const name of ['speed', 'minecraft:hero_of_the_village', 'minecraft:breath_of_the_nautilus']) assert.equal(isBeneficialEffect(effect(name)), true, name);
});

await test('harmful, neutral, and foreign effects do not', () => {
  for (const name of ['minecraft:poison', 'minecraft:glowing', 'other:speedy']) assert.equal(isBeneficialEffect(effect(name)), false, name);
});
