import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ENDERMAN_EYES, SHEEP_WOOL, TEXTURED_ENTITIES, entityTextures, isBoat } from './entity-texture-paths.ts';

const VERSIONS = ['1.8.9', '1.20.1', '1.21.1', '1.21.4', '1.21.11', '26.1.2', '26.2', '26.3', '26.4'];
const NOT_IN_VERSION: Readonly<Record<string, readonly string[]>> = {
  '1.8.9': ['boat', 'chest_boat', 'wandering_trader', 'husk', 'drowned', 'stray'],
};

function texturesByVersion(): ReadonlyMap<string, ReadonlySet<string>> {
  const versions = new Map<string, Set<string>>();
  let current = new Set<string>();
  for (const line of readFileSync(new URL('entity-texture-names.txt', import.meta.url), 'utf8').split('\n')) {
    const version = /^\[(.+)\]$/.exec(line)?.[1];
    if (version !== undefined) {
      current = new Set();
      versions.set(version, current);
    } else if (line !== '') current.add(`textures/entity/${line}.png`);
  }
  return versions;
}

void test('every supported version has a texture for every entity with a model', () => {
  const versions = texturesByVersion();
  assert.deepEqual([...versions.keys()], VERSIONS);
  for (const [version, textures] of versions) {
    const missing = TEXTURED_ENTITIES.filter((name) => !entityTextures(name, 0).some((path) => textures.has(path)));
    assert.deepEqual(missing.sort(), [...NOT_IN_VERSION[version] ?? []].sort(), version);
    for (const overlay of [ENDERMAN_EYES, SHEEP_WOOL]) assert.ok(overlay.some((path) => textures.has(path)), version);
  }
});

void test('a boat takes the texture of its wood, with or without a chest', () => {
  const woods = [
    ['boat', 'oak'], ['chest_boat', 'oak'], ['oak_boat', 'oak'], ['dark_oak_chest_boat', 'dark_oak'], ['bamboo_raft', 'bamboo'], ['bamboo_chest_raft', 'bamboo'],
  ] as const;
  for (const [name, wood] of woods) {
    assert.ok(isBoat(name));
    assert.deepEqual(entityTextures(name, 0), [`textures/entity/boat/${wood}.png`]);
  }
  assert.ok(!isBoat('minecart'));
});

void test('a horse takes the texture of its color, whatever its markings are', () => {
  assert.deepEqual(entityTextures('horse', 3 | (2 << 8)), ['textures/entity/horse/horse_brown.png']);
  assert.deepEqual(entityTextures('horse', 200), ['textures/entity/horse/horse_white.png']);
});

void test('an entity without a model has no texture', () => {
  assert.deepEqual(entityTextures('warden', 0), []);
});
