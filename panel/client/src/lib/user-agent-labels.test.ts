import test from 'node:test';
import assert from 'node:assert/strict';

import { detectBrowser, detectOperatingSystem } from './user-agent-labels.ts';

const IPHONE_SAFARI = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1';
const IPHONE_CHROME = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/123.0.6312.52 Mobile/15E148 Safari/604.1';
const IPHONE_FIREFOX = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) FxiOS/124.0 Mobile/15E148 Safari/605.1.15';
const IPHONE_EDGE = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 EdgiOS/123.2420.56 Mobile/15E148 Safari/605.1.15';
const IPAD_SAFARI = 'Mozilla/5.0 (iPad; CPU OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1';
const ANDROID_CHROME = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.6312.80 Mobile Safari/537.36';
const ANDROID_FIREFOX = 'Mozilla/5.0 (Android 14; Mobile; rv:124.0) Gecko/124.0 Firefox/124.0';
const MAC_SAFARI = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_4) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Safari/605.1.15';
const WINDOWS_EDGE = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36 Edg/123.0.2420.65';
const LINUX_FIREFOX = 'Mozilla/5.0 (X11; Linux x86_64; rv:124.0) Gecko/20100101 Firefox/124.0';

await test('iPhone browsers are named by their own engine label on iOS', () => {
  assert.equal(detectBrowser(IPHONE_SAFARI), 'Safari');
  assert.equal(detectBrowser(IPHONE_CHROME), 'Chrome');
  assert.equal(detectBrowser(IPHONE_FIREFOX), 'Firefox');
  assert.equal(detectBrowser(IPHONE_EDGE), 'Edge');
  for (const userAgent of [IPHONE_SAFARI, IPHONE_CHROME, IPHONE_FIREFOX, IPHONE_EDGE, IPAD_SAFARI]) {
    assert.equal(detectOperatingSystem(userAgent), 'iOS');
  }
});

await test('Android devices are not reported as Linux', () => {
  assert.equal(detectBrowser(ANDROID_CHROME), 'Chrome');
  assert.equal(detectOperatingSystem(ANDROID_CHROME), 'Android');
  assert.equal(detectBrowser(ANDROID_FIREFOX), 'Firefox');
  assert.equal(detectOperatingSystem(ANDROID_FIREFOX), 'Android');
});

await test('desktop browsers keep their labels', () => {
  assert.equal(detectBrowser(MAC_SAFARI), 'Safari');
  assert.equal(detectOperatingSystem(MAC_SAFARI), 'macOS');
  assert.equal(detectBrowser(WINDOWS_EDGE), 'Edge');
  assert.equal(detectOperatingSystem(WINDOWS_EDGE), 'Windows');
  assert.equal(detectBrowser(LINUX_FIREFOX), 'Firefox');
  assert.equal(detectOperatingSystem(LINUX_FIREFOX), 'Linux');
});

await test('an unknown agent has no labels', () => {
  assert.equal(detectBrowser('curl/8.4.0'), null);
  assert.equal(detectOperatingSystem('curl/8.4.0'), null);
  assert.equal(detectBrowser(''), null);
});
