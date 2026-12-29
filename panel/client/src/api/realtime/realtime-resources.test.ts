import test from 'node:test';
import assert from 'node:assert/strict';
import { fromBinary } from '@bufbuild/protobuf';
import { PanelInvalidatedEventSchema, PanelResource, Topic, TopicSchema } from '@proto/modl/v1/realtime_pb.ts';

import { linkedPlayersQueryKey, playerQueryKey } from '@/features/player/player-query-keys.ts';
import { PANEL_TOPICS, panelResourceTargets } from './realtime-resources.ts';

const PLAYER = '11111111-1111-1111-1111-111111111111';
const UNKNOWN_RESOURCE_EVENT = Uint8Array.of(0x08, 0x8f, 0x4e);

await test('every resource of the protocol makes something load again', () => {
  for (const resource of Object.values(PanelResource).filter((value) => typeof value === 'number')) {
    const targets = panelResourceTargets(resource);
    assert.equal(targets.length > 0, resource !== PanelResource.UNSPECIFIED, PanelResource[resource]);
  }
});

await test('a resource that this build does not know changes nothing', () => {
  const event = fromBinary(PanelInvalidatedEventSchema, UNKNOWN_RESOURCE_EVENT);
  assert.deepEqual(panelResourceTargets(event.resource, 'anything'), []);
});

await test('an event with an id reaches only that player', () => {
  const targets = panelResourceTargets(PanelResource.PLAYERS, ` ${PLAYER} `);
  assert.deepEqual(targets, [playerQueryKey(PLAYER), linkedPlayersQueryKey(PLAYER)]);
});

await test('the panel asks for every panel topic of the protocol', () => {
  const panelTopics = TopicSchema.values.filter(({ name }) => name.startsWith('TOPIC_PANEL_')).map(({ number }) => number);
  assert.deepEqual([...PANEL_TOPICS].map(Number).sort((left, right) => left - right), panelTopics.sort((left, right) => left - right));
  assert.equal(PANEL_TOPICS.includes(Topic.UNSPECIFIED), false);
});
