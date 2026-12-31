import test from 'node:test';
import assert from 'node:assert/strict';
import type { KnowledgebaseCategory } from '@/features/knowledgebase/knowledgebase-types';
import { newArticleItem, openedArticle } from './article-item.ts';

const article = { id: '6f1c-new-22', title: 'Chat rules', slug: 'chat-rules', ordinal: 0, isVisible: true, categoryId: 'a-new-1' };
const categories: KnowledgebaseCategory[] = [{ id: 'a-new-1', name: 'Rules', slug: 'rules', ordinal: 0, articles: [article] }];

await test('a new article opens in its category', () => {
  assert.deepEqual(openedArticle(newArticleItem('a-new-1'), categories), { kind: 'new', categoryId: 'a-new-1' });
});

await test('a saved article opens by its id', () => {
  assert.deepEqual(openedArticle('6f1c-new-22', categories), { kind: 'saved', article });
});

await test('nothing opens for an unknown category or article', () => {
  assert.equal(openedArticle(newArticleItem('gone'), categories), null);
  assert.equal(openedArticle('gone', categories), null);
});
