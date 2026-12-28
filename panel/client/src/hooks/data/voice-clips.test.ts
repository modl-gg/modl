import test, { mock } from 'node:test';
import assert from 'node:assert/strict';
import { create, toJsonString } from '@bufbuild/protobuf';
import { QueryClient, QueryObserver } from '@tanstack/react-query';
import { VoiceTranscriptResponseSchema } from '@proto/modl/v1/transcription_pb.ts';
import { ApiHttpError } from '../../lib/http-error.ts';
import { VoiceClipChangedError, reloadingChangedClip, voiceClipQueryKey } from './voice-clip-revision.ts';
import { fetchVoiceClipFile, voiceTranscriptQuery } from './voice-clips.ts';

const STORAGE = { getItem: () => null, setItem: () => undefined, removeItem: () => undefined };
const JSON_ANSWER = { headers: { 'Content-Type': 'application/json' } };

Object.defineProperty(globalThis, 'window', {
  configurable: true,
  value: { location: { origin: 'http://panel.test', href: 'http://panel.test/', pathname: '/panel', search: '' }, localStorage: STORAGE },
});

function transcript(revision: string): Response {
  return new Response(toJsonString(VoiceTranscriptResponseSchema, create(VoiceTranscriptResponseSchema, {
    clipId: 'clip',
    revision,
    segments: [{ trackIndex: 1, segmentIndex: 0, text: 'hello' }],
  })), JSON_ANSWER);
}

async function openClip(client: QueryClient): Promise<{ readonly loads: () => number; readonly close: () => void }> {
  const load = mock.fn(async () => Promise.resolve('details'));
  const query = { queryKey: voiceClipQueryKey('clip'), queryFn: load };
  await client.query(query);
  const close = new QueryObserver(client, { ...query, staleTime: Infinity }).subscribe(() => undefined);
  return { loads: () => load.mock.callCount(), close };
}

await test('a transcript of the shown revision is used', async () => {
  const client = new QueryClient();
  const fetched = mock.method(globalThis, 'fetch', async () => Promise.resolve(transcript('a')));
  try {
    const result = await client.query(voiceTranscriptQuery({ id: 'clip', revision: 'a' }));
    assert.deepEqual(result?.lines.map((line) => line.text), ['hello']);
  } finally {
    fetched.mock.restore();
    client.clear();
  }
});

await test('a transcript of another revision is refused and the clip is loaded again first', async () => {
  const client = new QueryClient();
  const clip = await openClip(client);
  const fetched = mock.method(globalThis, 'fetch', async () => Promise.resolve(transcript('b')));
  const query = voiceTranscriptQuery({ id: 'clip', revision: 'a' });
  try {
    await assert.rejects(client.query(query), VoiceClipChangedError);
    assert.equal(clip.loads(), 2);
    assert.equal(client.getQueryData(query.queryKey), undefined);
  } finally {
    clip.close();
    fetched.mock.restore();
    client.clear();
  }
});

await test('the file request names the shown revision and a refusal loads the clip again', async () => {
  const client = new QueryClient();
  const clip = await openClip(client);
  const requested: string[] = [];
  const fetched = mock.method(globalThis, 'fetch', async (input: string | URL | Request) => {
    requested.push(input instanceof Request ? input.url : input.toString());
    return Promise.resolve(new Response(JSON.stringify({ status: 409, code: 'VOICE_CLIP_CHANGED', message: 'changed' }), { status: 409, ...JSON_ANSWER }));
  });
  try {
    await assert.rejects(reloadingChangedClip(client, 'clip', async () => fetchVoiceClipFile({ id: 'clip', revision: 'a' }, true)), ApiHttpError);
    assert.equal(clip.loads(), 2);
    assert.equal(requested.length, 1);
    assert.match(requested[0] ?? '', /\/v1\/panel\/voice-clips\/clip\/file\?revision=a&download=true$/);
  } finally {
    clip.close();
    fetched.mock.restore();
    client.clear();
  }
});

await test('another failure leaves the clip alone', async () => {
  const client = new QueryClient();
  const clip = await openClip(client);
  await assert.rejects(reloadingChangedClip(client, 'clip', async () => Promise.reject(new Error('offline'))), /offline/);
  assert.equal(clip.loads(), 1);
  clip.close();
  client.clear();
});
