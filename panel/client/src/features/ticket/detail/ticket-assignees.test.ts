import assert from 'node:assert/strict';
import test from 'node:test';
import { assigneeChoices, matchingChoices, withAssigneeToggled } from './ticket-assignees.ts';

await test('everyone is offered once, yourself first and people who left the staff last', () => {
  const own = { name: 'byteful', minecraftUuid: 'b' };
  const luna = { name: 'LunaBuilds', minecraftUuid: 'l' };
  const choices = assigneeChoices(own, [luna, { name: 'Byteful', minecraftUuid: 'b' }], ['lunabuilds', 'oldmod']);
  assert.deepEqual(choices, [own, luna, { name: 'oldmod', minecraftUuid: '' }]);
  assert.deepEqual(matchingChoices(choices, ' LUNA '), [luna]);
});

await test('picking a name adds it and picking it again removes it, in any spelling', () => {
  assert.deepEqual(withAssigneeToggled(['oldmod'], 'LunaBuilds'), ['oldmod', 'LunaBuilds']);
  assert.deepEqual(withAssigneeToggled(['oldmod', 'lunabuilds'], 'LunaBuilds'), ['oldmod']);
});
