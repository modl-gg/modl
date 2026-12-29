import test from 'node:test';
import assert from 'node:assert/strict';
import { hasNoModel, shadowRadius, showsNameWhileInvisible } from './entity-kinds.ts';

await test('display, interaction, and marker entities draw nothing and cast no shadow', () => {
  for (const type of ['interaction', 'marker', 'block_display', 'item_display', 'text_display']) {
    assert.ok(hasNoModel(type));
    assert.equal(shadowRadius(type), 0);
    assert.ok(showsNameWhileInvisible(type));
  }
});

await test('armor stand holograms keep their names while invisible and other mobs do not', () => {
  assert.ok(showsNameWhileInvisible('armor_stand'));
  assert.ok(!hasNoModel('armor_stand'));
  assert.ok(!showsNameWhileInvisible('player'));
  assert.ok(!showsNameWhileInvisible('zombie'));
});

await test('unknown entities keep the default shadow', () => {
  assert.equal(shadowRadius('warden'), 0.5);
  assert.equal(shadowRadius('spider'), 1);
});
