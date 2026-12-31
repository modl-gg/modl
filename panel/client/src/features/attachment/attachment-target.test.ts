import test from 'node:test';
import assert from 'node:assert/strict';
import { createMediaTrustPolicy } from '../media/evidence-utils.ts';
import { attachmentTarget, previewKindOf, storedDownloadUrl, targetName } from './attachment-target.ts';

const ORIGIN = 'http://203.0.113.7:8080';
const policy = createMediaTrustPolicy(ORIGIN, 'https://media.example.com/bucket');
const UPLOADS = '/v1/storage/objects/modl_instance/tickets/T-1/0b7f7a44-52c3-4a9e-9d0c-2f1f0f2f9f11-';

function actionOf(url: string, name = 'file'): string {
  return attachmentTarget({ url, name }, policy).action;
}

await test('stored files with a known extension open in the viewer', () => {
  const expected = { png: 'image', GIF: 'image', mp4: 'video', mkv: 'video', mp3: 'audio', pdf: 'pdf', log: 'text', md: 'text' };
  for (const [extension, kind] of Object.entries(expected)) assert.equal(previewKindOf(`file.${extension}`), kind);
  assert.deepEqual(attachmentTarget({ url: `${UPLOADS}shot.png`, name: 'shot.png' }, policy), {
    action: 'preview',
    file: { kind: 'image', url: `${UPLOADS}shot.png`, name: 'shot.png', downloadUrl: `${UPLOADS}shot.png?download=true` },
  });
});

await test('scriptable, packed, and unknown files are only downloaded', () => {
  for (const extension of ['svg', 'html', 'htm', 'xml', 'xhtml', 'js', 'jar', 'zip', 'gz', 'docx', 'json', '']) {
    assert.equal(actionOf(`${UPLOADS}file${extension === '' ? '' : `.${extension}`}`), 'download');
  }
});

await test('the stored address decides, not the name the uploader gave', () => {
  const target = attachmentTarget({ url: `${UPLOADS}tool.jar`, name: 'holiday.png' }, policy);
  assert.equal(target.action, 'download');
  assert.equal(targetName(target), 'tool.jar');
});

await test('a query or fragment never adds an extension', () => {
  assert.equal(actionOf(`${UPLOADS}page.html?x=.png`), 'download');
  assert.equal(actionOf(`${UPLOADS}page.html#.png`), 'download');
});

await test('names keep other languages and lose characters that hide the real ending', () => {
  assert.equal(targetName(attachmentTarget({ url: `${UPLOADS}_____.pdf`, name: 'отчёт.pdf' }, policy)), 'отчёт.pdf');
  assert.equal(targetName(attachmentTarget({ url: `${UPLOADS}photognp.exe`, name: 'photo\u202egnp.exe' }, policy)), 'photognp.exe');
  assert.equal(targetName(attachmentTarget({ url: `${UPLOADS}notes.txt`, name: '' }, policy)), 'notes.txt');
});

await test('an address given as the name is shown as the file name', () => {
  assert.equal(targetName(attachmentTarget({ url: `${UPLOADS}shot.png`, name: `${UPLOADS}shot.png` }, policy)), 'shot.png');
});

await test('bucket files are downloaded through the panel', () => {
  const target = attachmentTarget({ url: 'https://media.example.com/bucket/modl_instance/evidence/a.pdf', name: 'a.pdf' }, policy);
  assert.equal(target.action === 'preview' && target.file.downloadUrl, '/v1/storage/objects/modl_instance/evidence/a.pdf?download=true');
});

await test('other addresses show where they lead and are never previewed', () => {
  assert.deepEqual(attachmentTarget({ url: 'https://files.example.net/a.png', name: 'a.png' }, policy), {
    action: 'leave', name: 'a.png', url: 'https://files.example.net/a.png',
  });
  const disguised = attachmentTarget({ url: 'https://media.example.com@evil.example.net/a.png', name: '' }, policy);
  assert.deepEqual(disguised, { action: 'none', name: '' });
  assert.equal(actionOf(`${ORIGIN}/v1/storage/objects/..%2Fa.png`), 'leave');
});

await test('a stored file behind an encoded address still needs a confirmation', () => {
  for (const path of ['/%761/storage/objects/', '/v1/%73torage/objects/', '//203.0.113.7:8080/%76%31/storage/objects/']) {
    assert.notEqual(actionOf(`${path}modl_instance/tickets/T-1/tool.jar`), 'visit');
    assert.notEqual(actionOf(`${path}modl_instance/tickets/T-1/tool.jar`), 'preview');
  }
});

await test('pages of this panel open directly and unusable addresses do nothing', () => {
  assert.equal(actionOf(`${ORIGIN}/panel/tickets/REPORT-1`), 'visit');
  assert.equal(actionOf('/panel/tickets/REPORT-1'), 'visit');
  assert.equal(actionOf('/panel/../v1/anything'), 'leave');
  assert.equal(actionOf('javascript:alert(1)//a.png'), 'none');
  assert.equal(actionOf('//evil.example.net/a.png'), 'none');
  assert.equal(actionOf(''), 'none');
});

await test('only files stored here have a download address to check', () => {
  const urlOf = (url: string) => storedDownloadUrl(attachmentTarget({ url, name: 'file' }, policy));
  assert.equal(urlOf(`${UPLOADS}shot.png`), `${UPLOADS}shot.png?download=true`);
  assert.equal(urlOf(`${UPLOADS}pack.zip`), `${UPLOADS}pack.zip?download=true`);
  assert.equal(urlOf('https://files.example.net/a.png'), null);
  assert.equal(urlOf('/panel/tickets/T-1'), null);
  assert.equal(urlOf(''), null);
});
