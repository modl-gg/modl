import test from 'node:test';
import assert from 'node:assert/strict';
import { QueryClient, QueryObserver } from '@tanstack/react-query';
import { sharedVoiceClipFileQuery, voiceClipFileQuery, voiceClipFileQueryKey, type VoiceClipFileLoader } from './voice-clip-file.ts';

interface Watched {
  subscribe(listener: (result: { readonly isSuccess: boolean }) => void): () => void;
}

async function loadsAfterFullRefresh(watch: (client: QueryClient, load: VoiceClipFileLoader) => Watched): Promise<number> {
  let loads = 0;
  const client = new QueryClient();
  const watched = watch(client, async () => {
    loads += 1;
    return Promise.resolve(new Uint8Array(1));
  });
  await new Promise<void>((resolve) => {
    watched.subscribe((result) => {
      if (result.isSuccess) resolve();
    });
  });
  await client.invalidateQueries();
  client.clear();
  return loads;
}

await test('a full refresh does not download an open clip again', async () => {
  assert.equal(await loadsAfterFullRefresh((client, load) => new QueryObserver(client, voiceClipFileQuery('clip-1', load))), 1);
  assert.equal(await loadsAfterFullRefresh((client, load) => new QueryObserver(client, sharedVoiceClipFileQuery('/shared/file', load))), 1);
});

await test('a full refresh loads any other open query again', async () => {
  assert.equal(await loadsAfterFullRefresh((client, load) => new QueryObserver(client, { queryKey: ['tickets'], queryFn: load })), 2);
});

await test('the file of a deleted clip is found under its key', () => {
  assert.deepEqual(voiceClipFileQuery('clip-1', async () => Promise.resolve(new Uint8Array(1))).queryKey, voiceClipFileQueryKey('clip-1'));
});
