import type { QuickResponseAction, QuickResponseCategory, QuickResponsesConfiguration } from '@/features/ticket/quick-responses.ts';
import { movedItem, renumbered } from '@/lib/sorting/move-item.ts';

export type QuickResponseActionDraft = Omit<QuickResponseAction, 'order'>;

export type QuickResponseCategoryDraft = Omit<QuickResponseCategory, 'order'>;

const UNPLACED = -1;

function withCategories(config: QuickResponsesConfiguration, categories: readonly QuickResponseCategory[]): QuickResponsesConfiguration {
  return { ...config, categories: renumbered(categories) };
}

function withActions(category: QuickResponseCategory, actions: readonly QuickResponseAction[]): QuickResponseCategory {
  return { ...category, actions: renumbered(actions) };
}

function upserted<Item extends { id: string }>(items: readonly Item[], entry: Item): Item[] {
  return items.some((candidate) => candidate.id === entry.id)
    ? items.map((candidate) => (candidate.id === entry.id ? entry : candidate))
    : [...items, entry];
}

export function withCategory(
  config: QuickResponsesConfiguration,
  categoryId: string,
  update: (category: QuickResponseCategory) => QuickResponseCategory,
): QuickResponsesConfiguration {
  return { ...config, categories: config.categories.map((category) => (category.id === categoryId ? update(category) : category)) };
}

export function movedCategory(config: QuickResponsesConfiguration, dragIndex: number, hoverIndex: number): QuickResponsesConfiguration {
  return withCategories(config, movedItem(config.categories, dragIndex, hoverIndex));
}

export function movedAction(category: QuickResponseCategory, dragIndex: number, hoverIndex: number): QuickResponseCategory {
  return withActions(category, movedItem(category.actions, dragIndex, hoverIndex));
}

export function upsertedCategory(config: QuickResponsesConfiguration, draft: QuickResponseCategoryDraft): QuickResponsesConfiguration {
  return withCategories(config, upserted(config.categories, { ...draft, order: UNPLACED }));
}

export function upsertedAction(category: QuickResponseCategory, draft: QuickResponseActionDraft): QuickResponseCategory {
  return withActions(category, upserted(category.actions, { ...draft, order: UNPLACED }));
}

export function withoutCategory(config: QuickResponsesConfiguration, categoryId: string): QuickResponsesConfiguration {
  return withCategories(config, config.categories.filter((category) => category.id !== categoryId));
}

export function withoutAction(category: QuickResponseCategory, actionId: string): QuickResponseCategory {
  return withActions(category, category.actions.filter((action) => action.id !== actionId));
}
