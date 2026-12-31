import type { KnowledgebaseArticleStub, KnowledgebaseCategory } from '@/features/knowledgebase/knowledgebase-types';

const NEW_ARTICLE_PREFIX = 'new-';

export function newArticleItem(categoryId: string): string {
  return `${NEW_ARTICLE_PREFIX}${categoryId}`;
}

export type OpenedArticle =
  | { kind: 'new'; categoryId: string }
  | { kind: 'saved'; article: KnowledgebaseArticleStub };

export function openedArticle(item: string, categories: readonly KnowledgebaseCategory[]): OpenedArticle | null {
  if (item.startsWith(NEW_ARTICLE_PREFIX)) {
    const categoryId = item.slice(NEW_ARTICLE_PREFIX.length);
    return categories.some((category) => category.id === categoryId) ? { kind: 'new', categoryId } : null;
  }
  const article = categories.flatMap((category) => category.articles).find(({ id }) => id === item);
  return article === undefined ? null : { kind: 'saved', article };
}
