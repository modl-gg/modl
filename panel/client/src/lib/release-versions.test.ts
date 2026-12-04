import test from 'node:test';
import assert from 'node:assert/strict';

import { compatiblePluginVersions, pluginRunsWith } from './release-versions.ts';

void test('a stable release accepts every plugin of its line', () => {
  assert.equal(compatiblePluginVersions('3.1.4'), '3.1.x');
  assert.equal(pluginRunsWith('3.1.0', '3.1.4'), true);
  assert.equal(pluginRunsWith('3.0.9', '3.1.4'), false);
});

void test('a release candidate accepts only its exact version', () => {
  assert.equal(compatiblePluginVersions('3.0.1-rc.1'), '3.0.1-rc.1');
  assert.equal(pluginRunsWith('3.0.1-rc.1', '3.0.1-rc.1'), true);
  assert.equal(pluginRunsWith('3.0.0', '3.0.1-rc.1'), false);
  assert.equal(pluginRunsWith('3.0.0-rc.1', '3.0.0'), false);
});
