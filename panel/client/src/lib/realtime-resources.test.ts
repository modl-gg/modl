import test from 'node:test';
import assert from 'node:assert/strict';
import { PanelResource, PanelResourceSchema, Topic, TopicSchema } from '@proto/modl/v1/realtime_pb.ts';

import { linkedPlayersQueryKey, playerQueryKey } from '../hooks/data/player-query-keys.ts';
import { PANEL_TOPICS, panelResourceTargets } from './realtime-resources.ts';

const PLAYER = '11111111-1111-1111-1111-111111111111';

await test('every resource of the protocol makes something load again', () => {
  for (const { name, number } of PanelResourceSchema.values) {
    const targets = panelResourceTargets(number);
    assert.equal(targets.length > 0, number !== Number(PanelResource.UNSPECIFIED), name);
  }
});

await test('a resource that this build does not know changes nothing', () => {
  const unknownResource: number = 9_999;
  assert.deepEqual(panelResourceTargets(unknownResource, 'anything'), []);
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
