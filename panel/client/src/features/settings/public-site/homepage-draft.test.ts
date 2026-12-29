import test from 'node:test';
import assert from 'node:assert/strict';
import type { FooterLink, HomepageCardDraft, HomepageSettings } from '@/features/homepage/homepage-settings';
import { HOMEPAGE_CARD_LIMITS, HOMEPAGE_TEXT_LIMITS } from '@/features/settings/limits';
import {
  editableFooterLinks,
  homepageDraftOf,
  homepageSettingsOf,
  isFooterLinkValid,
  isHomepageCardValid,
  isHomepageDraftValid,
} from './homepage-draft.ts';

const DISCORD: FooterLink = { label: 'Discord', url: 'https://discord.gg/example', kind: 'discord' };
const STORE: FooterLink = { label: 'Store', url: 'https://store.example.com', kind: 'store' };
const VOTE: FooterLink = { label: 'Vote', url: 'https://vote.example.com', kind: 'vote' };

const CARD: HomepageCardDraft = {
  id: 'card-1',
  title: 'Rules',
  description: 'What is allowed',
  icon: 'BookOpen',
  actionType: 'url',
  actionUrl: 'https://example.com/rules',
  categoryId: '',
  categoryName: '',
  enabled: true,
};

const SETTINGS: HomepageSettings = {
  enabled: true,
  tagline: 'Survival since 2015',
  serverAddress: 'play.example.com',
  showPlayerCount: true,
  footerLinks: [DISCORD, STORE],
  cards: [CARD],
};

await test('a link keeps its id when an earlier link disappears', () => {
  const before = editableFooterLinks([DISCORD, STORE, VOTE]);
  const after = editableFooterLinks([STORE, VOTE]);
  assert.deepEqual(after.map((link) => link.id), before.slice(1).map((link) => link.id));
});

await test('the id of a removed link names no other link', () => {
  const removed = editableFooterLinks([DISCORD, STORE])[0]?.id;
  assert.ok(editableFooterLinks([STORE, VOTE]).every((link) => link.id !== removed));
});

await test('two equal links get different ids', () => {
  const ids = editableFooterLinks([DISCORD, DISCORD]).map((link) => link.id);
  assert.equal(new Set(ids).size, 2);
});

await test('a link needs a label and an absolute web address within the limits', () => {
  const cases: readonly (readonly [string, FooterLink, boolean])[] = [
    ['plain', DISCORD, true],
    ['blank label', { ...DISCORD, label: '  ' }, false],
    ['longest label', { ...DISCORD, label: 'a'.repeat(HOMEPAGE_TEXT_LIMITS.footerLinkLabelLength) }, true],
    ['label too long', { ...DISCORD, label: 'a'.repeat(HOMEPAGE_TEXT_LIMITS.footerLinkLabelLength + 1) }, false],
    ['relative address', { ...DISCORD, url: '/knowledgebase' }, false],
    ['script address', { ...DISCORD, url: 'javascript:alert(1)' }, false],
    ['address too long', { ...DISCORD, url: `https://example.com/${'a'.repeat(HOMEPAGE_TEXT_LIMITS.footerLinkUrlLength)}` }, false],
  ];
  for (const [name, link, valid] of cases) assert.equal(isFooterLinkValid(link), valid, name);
});

await test('a card needs a title and a target within the limits', () => {
  const cases: readonly (readonly [string, HomepageCardDraft, boolean])[] = [
    ['plain', CARD, true],
    ['blank title', { ...CARD, title: ' ' }, false],
    ['longest title', { ...CARD, title: 'a'.repeat(HOMEPAGE_CARD_LIMITS.titleLength) }, true],
    ['title too long', { ...CARD, title: 'a'.repeat(HOMEPAGE_CARD_LIMITS.titleLength + 1) }, false],
    ['longest description', { ...CARD, description: 'a'.repeat(HOMEPAGE_CARD_LIMITS.descriptionLength) }, true],
    ['description too long', { ...CARD, description: 'a'.repeat(HOMEPAGE_CARD_LIMITS.descriptionLength + 1) }, false],
    ['no address', { ...CARD, actionUrl: '' }, false],
    ['address too long', { ...CARD, actionUrl: `https://example.com/${'a'.repeat(HOMEPAGE_CARD_LIMITS.urlLength)}` }, false],
    ['no category', { ...CARD, actionType: 'category_dropdown' }, false],
    ['category', { ...CARD, actionType: 'category_dropdown', categoryId: 'category-1' }, true],
  ];
  for (const [name, card, valid] of cases) assert.equal(isHomepageCardValid(card), valid, name);
});

await test('an unchanged draft gives the stored settings back', () => {
  const draft = homepageDraftOf({ version: 4, value: SETTINGS });
  assert.equal(draft.version, 4);
  assert.equal(isHomepageDraftValid(draft.value), true);
  assert.deepEqual(homepageSettingsOf(draft.value), SETTINGS);
});

await test('the draft is refused above the number of links and cards', () => {
  const { value } = homepageDraftOf({ version: 1, value: SETTINGS });
  const links = Array.from({ length: HOMEPAGE_TEXT_LIMITS.footerLinks + 1 }, () => DISCORD);
  const cards = Array.from({ length: HOMEPAGE_CARD_LIMITS.cards + 1 }, (_, index) => ({ ...CARD, key: String(index) }));
  assert.equal(isHomepageDraftValid({ ...value, footerLinks: editableFooterLinks(links.slice(1)) }), true);
  assert.equal(isHomepageDraftValid({ ...value, footerLinks: editableFooterLinks(links) }), false);
  assert.equal(isHomepageDraftValid({ ...value, cards: cards.slice(1) }), true);
  assert.equal(isHomepageDraftValid({ ...value, cards }), false);
});
