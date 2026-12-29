import test from 'node:test';
import assert from 'node:assert/strict';
import { type EnvironmentInput, environment } from './environment.ts';
import type { Biome } from './world/biomes.ts';

const BRIGHT_BIOME: Biome = { temperature: 0.8, downfall: 0.4, grassColor: null, foliageColor: null, dryFoliageColor: null, waterColor: 0x3f76e4, grassModifier: 'none', skyColor: 0x00ff00, fogColor: 0xff0000 };

function overworld(radius: number, legacy: boolean): EnvironmentInput {
  return { dimension: 'minecraft:overworld', biome: BRIGHT_BIOME, radius, day: { timeOfDay: 6000, rain: 0, thunder: 0 }, legacy, fullBright: true };
}

function channels(color: number): number[] {
  return [(color >> 16) & 255, (color >> 8) & 255, color & 255];
}

await test('a radius beyond 32 chunks fogs like 32 chunks', () => {
  for (const legacy of [false, true]) {
    const capped = environment(overworld(512, legacy));
    const huge = environment(overworld(1e9, legacy));
    assert.equal(huge.fogColor, capped.fogColor);
    assert.equal(huge.skyTop, capped.skyTop);
    assert.equal(huge.skyHorizon, capped.skyHorizon);
  }
});

await test('fog and sky colors stay packed colors for any radius', () => {
  for (const radius of [32, 512, 1e6, Number.POSITIVE_INFINITY]) {
    const result = environment(overworld(radius, true));
    for (const color of [result.fogColor, result.skyTop, result.skyHorizon]) {
      assert.ok(color >= 0 && color <= 0xffffff);
      assert.deepEqual(channels(color).map((channel) => channel >= 0 && channel <= 255), [true, true, true]);
    }
  }
});
