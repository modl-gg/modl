import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';
import { repositoryFile } from '../../../../test-support/repository-files.ts';
import { platformLabel, platformLabelKey } from './platform-labels.ts';
import { z } from '@/lib/zod.ts';

const PLATFORM_TYPE = repositoryFile('minecraft/core/src/main/java/gg/modl/minecraft/core/boot/PlatformType.java');

function locale(code: string): Record<string, unknown> {
  return z.record(z.string(), z.unknown()).parse(JSON.parse(readFileSync(new URL(`../../locales/${code}.json`, import.meta.url), 'utf8')));
}

function pluginPlatforms(): string[] {
  const source = readFileSync(PLATFORM_TYPE, 'utf8');
  const body = /enum PlatformType \{([^;]*);/.exec(source)?.[1] ?? '';
  return body.split(',').map((name) => name.trim()).filter((name) => name !== '');
}

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'en',
  fallbackLng: false,
  resources: { en: { translation: locale('en') } },
  interpolation: { escapeValue: false },
});
const t = i18n.t.bind(i18n);

await test('every platform the plugin reports has a label key', () => {
  const platforms = pluginPlatforms();
  assert.deepEqual(new Set(platforms), new Set(['BUNGEECORD', 'FABRIC', 'FORGE', 'NEOFORGE', 'SPIGOT', 'VELOCITY']));
  for (const platform of platforms) {
    const key = platformLabelKey(platform);
    assert.ok(key !== undefined, platform);
    assert.notEqual(t(key), key, platform);
  }
});

await test('platforms are shown by their product names', () => {
  assert.equal(platformLabel('SPIGOT', t), 'Paper');
  assert.equal(platformLabel('spigot', t), 'Paper');
  assert.equal(platformLabel('VELOCITY', t), 'Velocity');
  assert.equal(platformLabel('BUNGEECORD', t), 'BungeeCord');
  assert.equal(platformLabel('FABRIC', t), 'Fabric');
  assert.equal(platformLabel('NEOFORGE', t), 'NeoForge');
  assert.equal(platformLabel('FORGE', t), 'Forge');
});

await test('an unknown platform is shown as reported', () => {
  assert.equal(platformLabel('SPONGE', t), 'SPONGE');
  assert.equal(platformLabel('', t), '');
});
