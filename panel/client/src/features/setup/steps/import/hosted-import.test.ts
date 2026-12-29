import test, { mock } from 'node:test';
import assert from 'node:assert/strict';
import { create } from '@bufbuild/protobuf';
import { MutationObserver, QueryClient, QueryObserver } from '@tanstack/react-query';

import { HostedImportStateSchema, HostedImportStatus } from '@proto/modl/v1/hosted_import_pb.ts';
import { IMPORT_QUERY_KEY, importMutationOptions, importPreviewQueryKey, type ImportState } from './hosted-import.ts';

const IMPORT_ID = 'import-1';

await test('starting an import records its new state and never asks for the archive preview again', async () => {
  const client = new QueryClient();
  const previewRequest = mock.fn(() => 'preview');
  const stopWatching = new QueryObserver(client, {
    queryKey: importPreviewQueryKey(IMPORT_ID),
    queryFn: previewRequest,
    initialData: 'preview',
    staleTime: Infinity,
  }).subscribe(() => undefined);

  await new MutationObserver(client, importMutationOptions(client, async (importId: string) => Promise.resolve(
    create(HostedImportStateSchema, { importId, status: HostedImportStatus.APPLYING }),
  ))).mutate(IMPORT_ID);

  assert.equal(client.getQueryData<ImportState>(IMPORT_QUERY_KEY)?.status, 'applying');
  assert.equal(client.getQueryState(importPreviewQueryKey(IMPORT_ID))?.isInvalidated, false);
  assert.equal(previewRequest.mock.callCount(), 0);
  stopWatching();
  client.clear();
});

await test('a refused import action reads the import state again', async () => {
  const client = new QueryClient();
  client.setQueryData(IMPORT_QUERY_KEY, null);

  await assert.rejects(new MutationObserver(client, importMutationOptions(client, async (importId: string) => Promise.reject(
    new Error(importId),
  ))).mutate(IMPORT_ID));

  assert.equal(client.getQueryState(IMPORT_QUERY_KEY)?.isInvalidated, true);
  client.clear();
});
