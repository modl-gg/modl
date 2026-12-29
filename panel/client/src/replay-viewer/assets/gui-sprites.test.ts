import test from 'node:test';
import assert from 'node:assert/strict';
import { legacySprite } from './gui-sprites.ts';

const SHEET_SIZE = 256;

const EFFECTS_WITH_ICONS = [
  'speed', 'slowness', 'haste', 'mining_fatigue', 'strength', 'jump_boost', 'nausea', 'regeneration', 'resistance', 'fire_resistance',
  'water_breathing', 'invisibility', 'blindness', 'night_vision', 'hunger', 'weakness', 'poison', 'wither', 'health_boost', 'absorption',
  'glowing', 'levitation', 'luck', 'unluck', 'slow_falling', 'conduit_power', 'dolphins_grace',
];

await test('every effect icon before 1.14 has its own cell inside the inventory sheet', () => {
  const cells = new Set<string>();
  for (const effect of EFFECTS_WITH_ICONS) {
    const sprite = legacySprite(`mob_effect/${effect}`);
    assert.ok(sprite !== null, effect);
    assert.equal(sprite.texture, 'gui/container/inventory');
    assert.ok(sprite.x + sprite.width <= SHEET_SIZE && sprite.y + sprite.height <= SHEET_SIZE, effect);
    cells.add(`${String(sprite.x)},${String(sprite.y)}`);
  }
  assert.equal(cells.size, EFFECTS_WITH_ICONS.length);
});

await test('the effects of 1.9 sit in the third row and those of 1.13 past the eighth column', () => {
  assert.deepEqual([legacySprite('mob_effect/levitation')?.x, legacySprite('mob_effect/levitation')?.y], [54, 234]);
  assert.deepEqual([legacySprite('mob_effect/slow_falling')?.x, legacySprite('mob_effect/slow_falling')?.y], [144, 198]);
  assert.equal(legacySprite('mob_effect/unknown'), null);
});
