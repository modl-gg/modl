import test from 'node:test';
import assert from 'node:assert/strict';
import { QueryClient, QueryObserver } from '@tanstack/react-query';
import { sharedVoiceClipFileQuery, voiceClipFileQuery, voiceClipFilesQueryKey, type VoiceClipFileLoader } from './voice-clip-file.ts';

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
  assert.equal(await loadsAfterFullRefresh((client, load) => new QueryObserver(client, voiceClipFileQuery('clip-1', 'a', load))), 1);
  assert.equal(await loadsAfterFullRefresh((client, load) => new QueryObserver(client, sharedVoiceClipFileQuery('/shared/file', load))), 1);
});

await test('a full refresh loads any other open query again', async () => {
  assert.equal(await loadsAfterFullRefresh((client, load) => new QueryObserver(client, { queryKey: ['tickets'], queryFn: load })), 2);
});

await test('every revision of a clip has its own file and a deleted clip drops them all', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { gcTime: Infinity } } });
  const before = voiceClipFileQuery('clip-1', 'a', async () => Promise.resolve(new Uint8Array([1])));
  const after = voiceClipFileQuery('clip-1', 'b', async () => Promise.resolve(new Uint8Array([2])));
  const watched = [before, after].map((query) => new QueryObserver(client, query).subscribe(() => undefined));

  assert.deepEqual(await client.query(before), new Uint8Array([1]));
  assert.deepEqual(await client.query(after), new Uint8Array([2]));

  client.removeQueries({ queryKey: voiceClipFilesQueryKey('clip-1') });
  assert.equal(client.getQueryData(before.queryKey), undefined);
  assert.equal(client.getQueryData(after.queryKey), undefined);
  watched.forEach((stop) => { stop(); });
  client.clear();
});
