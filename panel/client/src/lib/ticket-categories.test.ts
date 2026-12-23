import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import {
  isReportCategory,
  offersAppealTools,
  ticketCategoryAliases,
  ticketCategoryOfId,
  ticketCategoryOfName,
  ticketFormTitleKey,
  TICKET_CATEGORIES,
} from './ticket-categories.ts';

const BACKEND_TICKET_CATEGORY = fileURLToPath(
  new URL('../../../../backend/src/main/java/gg/modl/backend/ticket/data/TicketCategory.java', import.meta.url),
);
const REPORT_BUCKET_NAMES: readonly string[] = ['report'];

interface BackendCategory {
  readonly id: string;
  readonly aliases: readonly string[];
}

function backendCategories(): BackendCategory[] {
  const source = readFileSync(BACKEND_TICKET_CATEGORY, 'utf8');
  const constants = [...source.matchAll(/^\s+([A-Z_]+)\("([a-z_]+)",/gm)];
  const aliases = [...source.matchAll(/\.alias\(([A-Z_]+), "([a-z_]+)"\)/g)];
  return constants.map(([, constant, id]) => ({
    id: id ?? '',
    aliases: aliases.filter(([, owner]) => owner === constant).map(([, , alias]) => alias ?? ''),
  }));
}

await test('the categories and aliases are the ones the backend TicketCategory accepts', () => {
  const backend = backendCategories();
  assert.deepEqual(backend.map((category) => category.id), [...TICKET_CATEGORIES]);
  for (const { id, aliases } of backend) {
    const category = ticketCategoryOfId(id);
    assert.notEqual(category, undefined, id);
    if (category === undefined) continue;
    const mirrored = aliases.filter((alias) => !REPORT_BUCKET_NAMES.includes(alias));
    assert.deepEqual([...ticketCategoryAliases(category)].sort(), [...mirrored].sort(), id);
  }
  const backendNames = backend.flatMap((category) => [category.id, ...category.aliases]);
  for (const bucket of REPORT_BUCKET_NAMES) {
    assert.ok(backendNames.includes(bucket), bucket);
    assert.equal(ticketCategoryOfName(bucket), undefined, bucket);
  }
});

await test('the legacy quick response appeal type resolves only in the panel', () => {
  const backendNames = backendCategories().flatMap((category) => [category.id, ...category.aliases]);
  assert.equal(backendNames.includes('punishment_appeal'), false);
  assert.equal(ticketCategoryOfName('punishment_appeal'), 'appeal');
});

await test('only the canonical ids the backend sends are ticket categories', () => {
  for (const category of TICKET_CATEGORIES) {
    assert.equal(ticketCategoryOfId(category), category);
  }
  assert.equal(ticketCategoryOfId('player_report'), undefined);
  assert.equal(ticketCategoryOfId('staff'), undefined);
});

await test('stored and typed names resolve through the aliases the backend accepts', () => {
  assert.equal(ticketCategoryOfName('player_report'), 'player');
  assert.equal(ticketCategoryOfName('Chat_Report'), 'chat');
  assert.equal(ticketCategoryOfName('bug'), 'bug');
  assert.equal(ticketCategoryOfName('punishment_appeal'), 'appeal');
  assert.equal(ticketCategoryOfName('staff'), 'application');
  assert.equal(ticketCategoryOfName('apply'), 'application');
  assert.equal(ticketCategoryOfName('report'), undefined);
  assert.equal(ticketCategoryOfName('feedback'), undefined);
});

await test('player and chat reports are the report categories and only appeals get appeal tools', () => {
  assert.deepEqual(TICKET_CATEGORIES.filter(isReportCategory), ['player', 'chat']);
  assert.deepEqual(TICKET_CATEGORIES.filter(offersAppealTools), ['appeal']);
});

await test('a ticket of an unknown category gets the generic form title', () => {
  assert.equal(ticketFormTitleKey(undefined), 'playerTicket.completeTicket');
  assert.equal(ticketFormTitleKey('application'), 'playerTicket.staffApplication');
});
