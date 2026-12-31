import { useCallback, useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { EyeOff, Plus } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import {
  useCreateKnowledgebaseCategory,
  useDeleteKnowledgebaseCategory,
  useKnowledgebaseCategories,
  useReorderKnowledgebaseArticles,
  useReorderKnowledgebaseCategories,
  useUpdateKnowledgebaseCategory,
} from '@/features/knowledgebase/knowledgebase';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useFlipList } from '@/lib/browser/use-flip';
import { useSortable } from '@/lib/sorting/use-sortable';
import { toast } from '@/components/ui/use-toast';
import { optionalField } from '@/lib/defined-fields';
import { KNOWLEDGEBASE_LIMITS } from '@/features/settings/limits';
import { refusalText } from '@/api/refusal-messages';
import { sameValue } from '@/features/settings/save/settings-save-model';
import type { KnowledgebaseArticleStub, KnowledgebaseCategory } from '@/features/knowledgebase/knowledgebase-types';
import { settingsItemPath } from '@/features/settings/settings-access';
import { newArticleItem } from './article-item';
import { useArticleDeletion } from './use-article-deletion';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { SettingsDndProvider } from '../save/SettingsDndProvider';
import { useSavedOrder } from '../save/use-saved-order';

const CATEGORY_DRAG_TYPE = 'category';
const ARTICLE_DRAG_TYPE = 'article';

const NO_CATEGORIES: readonly KnowledgebaseCategory[] = [];

interface CategoryDraft {
  opened: KnowledgebaseCategory | null;
  name: string;
  description: string;
}

function useKnowledgebaseFailureToast() {
  const { t } = useTranslation();

  return useCallback((error: unknown, fallbackKey: string) => {
    toast({ title: t('toast.error'), description: refusalText(error, t, t(fallbackKey)), variant: 'destructive' });
  }, [t]);
}

interface ArticleRowProps {
  article: KnowledgebaseArticleStub;
  index: number;
  count: number;
  categoryName: string;
  isSettling: () => boolean;
  onMove: (dragIndex: number, hoverIndex: number) => void;
  onDelete: (article: KnowledgebaseArticleStub) => void;
}

function ArticleRow({ article, index, count, categoryName, isSettling, onMove, onDelete }: ArticleRowProps) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const canModify = useSettingsPageCanModify();
  const editorPath = settingsItemPath('knowledgebase', article.id);
  const sortable = useSortable<HTMLDivElement>({
    type: ARTICLE_DRAG_TYPE,
    id: article.id,
    label: article.title,
    index,
    count,
    group: article.categoryId,
    groupLabel: categoryName,
    disabled: !canModify,
    isSettling,
    onMove,
  });

  return (
    <ListRow
      ref={sortable.ref}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={(
        <span className="flex items-center gap-2">
          <span className="min-w-0">{article.title}</span>
          {!article.isVisible && <EyeOff className="h-4 w-4 shrink-0 text-muted-foreground" role="img" aria-label={t('settings.knowledgebase.hiddenArticle')} />}
        </span>
      )}
      href={canModify ? editorPath : undefined}
      actions={canModify && (
        <>
          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.knowledgebase.editArticle')} onClick={() => { navigate(editorPath); }} />
          <IconAction variant="secondary" icon={TrashSolid} label={t('settings.knowledgebase.deleteArticleTitle')} destructive onClick={() => { onDelete(article); }} />
        </>
      )}
    />
  );
}

interface CategoryGroupProps {
  category: KnowledgebaseCategory;
  index: number;
  count: number;
  isSettling: () => boolean;
  onMove: (dragIndex: number, hoverIndex: number) => void;
  onEdit: (category: KnowledgebaseCategory) => void;
  onDelete: (category: KnowledgebaseCategory) => void;
  onDeleteArticle: (article: KnowledgebaseArticleStub) => void;
}

function CategoryGroup({ category, index, count, isSettling, onMove, onEdit, onDelete, onDeleteArticle }: CategoryGroupProps) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const { mutateAsync: reorderArticles } = useReorderKnowledgebaseArticles();
  const canModify = useSettingsPageCanModify();
  const sortable = useSortable<HTMLElement>({
    type: CATEGORY_DRAG_TYPE,
    id: category.id,
    label: category.name,
    index,
    count,
    disabled: !canModify,
    isSettling,
    onMove,
  });
  const articleOrder = useSavedOrder(category.articles, async (ordered) =>
    reorderArticles({ categoryId: category.id, orderedArticleIds: ordered.map((article) => article.id) }));
  const articleList = useFlipList<HTMLDivElement>(articleOrder.items.map((article) => article.id));

  return (
    <ListGroup
      ref={sortable.ref}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={category.name}
      count={articleOrder.items.length}
      actions={canModify && (
        <div className="flex shrink-0 gap-2">
          <IconAction
            variant="secondary"
            icon={Plus}
            label={t('settings.knowledgebase.addArticle')}
            onClick={() => { navigate(settingsItemPath('knowledgebase', newArticleItem(category.id))); }}
          />
          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.knowledgebase.editCategory')} onClick={() => { onEdit(category); }} />
          <IconAction variant="secondary" icon={TrashSolid} label={t('settings.knowledgebase.deleteCategoryTitle')} destructive onClick={() => { onDelete(category); }} />
        </div>
      )}
    >
      <ListRows ref={articleList.ref}>
        {articleOrder.items.map((article, articleIndex) => (
          <ArticleRow
            key={article.id}
            article={article}
            index={articleIndex}
            count={articleOrder.items.length}
            categoryName={category.name}
            isSettling={articleList.isSettling}
            onMove={articleOrder.move}
            onDelete={onDeleteArticle}
          />
        ))}
      </ListRows>
    </ListGroup>
  );
}

interface CategoryDialogProps {
  draft: CategoryDraft;
  isSaving: boolean;
  onChange: (draft: CategoryDraft) => void;
  onSubmit: () => void;
  onClose: () => void;
}

function CategoryDialog({ draft, isSaving, onChange, onSubmit, onClose }: CategoryDialogProps) {
  const { t } = useTranslation();
  const formId = useId();

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{draft.opened === null ? t('settings.knowledgebase.addCategory') : t('settings.knowledgebase.editCategory')}</DialogTitle>
        </DialogHeader>
        <form
          id={formId}
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault();
            onSubmit();
          }}
        >
          <div className="space-y-2">
            <Label htmlFor={`${formId}-name`}>{t('settings.knowledgebase.categoryName')}</Label>
            <Input id={`${formId}-name`} value={draft.name} maxLength={KNOWLEDGEBASE_LIMITS.categoryNameLength} onChange={(event) => onChange({ ...draft, name: event.target.value })} />
          </div>
          <div className="space-y-2">
            <Label htmlFor={`${formId}-description`}>{t('settings.knowledgebase.categoryDescriptionOptional')}</Label>
            <Input id={`${formId}-description`} value={draft.description} maxLength={KNOWLEDGEBASE_LIMITS.categoryDescriptionLength} onChange={(event) => onChange({ ...draft, description: event.target.value })} />
          </div>
        </form>
        <DialogFooter>
          <Button type="button" variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
          <Button type="submit" form={formId} disabled={isSaving || draft.name.trim() === ''}>{t('common.save')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}

export default function KnowledgebaseSettings() {
  const { t } = useTranslation();
  const [categoryDraft, setCategoryDraft] = useState<CategoryDraft | null>(null);
  const confirmation = useConfirmation();

  const categoriesLoad = useKnowledgebaseCategories();
  const categories = categoriesLoad.data;

  const createCategoryMutation = useCreateKnowledgebaseCategory();
  const updateCategoryMutation = useUpdateKnowledgebaseCategory();
  const deleteCategoryMutation = useDeleteKnowledgebaseCategory();
  const { mutateAsync: reorderCategories } = useReorderKnowledgebaseCategories();
  const categoryOrder = useSavedOrder(categories ?? NO_CATEGORIES, async (ordered) => reorderCategories(ordered.map((category) => category.id)));
  const categoryList = useFlipList<HTMLDivElement>(categoryOrder.items.map((category) => category.id));
  const articleDeletion = useArticleDeletion();
  const toastFailure = useKnowledgebaseFailureToast();

  const saveCategory = (draft: CategoryDraft) => {
    const name = draft.name.trim();
    if (name === '') return;
    const description = draft.description.trim();
    const callbacks = (failureKey: string) => ({
      onSuccess: () => { setCategoryDraft(null); },
      onError: (error: unknown) => { toastFailure(error, failureKey); },
    });
    if (draft.opened === null) {
      createCategoryMutation.mutate(
        { name, ...optionalField('description', description || undefined) },
        callbacks('settings.knowledgebase.categoryCreateFailed'),
      );
      return;
    }
    const { opened } = draft;
    const edited = { name, description };
    if (sameValue({ name: opened.name, description: opened.description ?? '' }, edited)) {
      setCategoryDraft(null);
      return;
    }
    updateCategoryMutation.mutate({ opened, edited }, callbacks('settings.knowledgebase.categoryUpdateFailed'));
  };

  const deleteCategory = async (category: KnowledgebaseCategory) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.knowledgebase.deleteCategoryTitle'),
      description: t('settings.knowledgebase.deleteCategoryConfirm', { name: category.name, count: category.articles.length }),
      action: t('common.delete'),
      destructive: true,
    });
    if (!confirmed) return;
    deleteCategoryMutation.mutate(category.id, {
      onError: (error) => { toastFailure(error, 'settings.knowledgebase.categoryDeleteFailed'); },
    });
  };

  if (categories === undefined) {
    return <SettingsLoadPlaceholder loads={[categoriesLoad]} failureMessage={t('settings.knowledgebase.loadFailed')} />;
  }

  return (
    <SettingsDndProvider>
      <SettingsPageAction>
        <SettingsPageActionButton
          icon={Plus}
          label={t('settings.knowledgebase.addCategory')}
          onClick={() => { setCategoryDraft({ opened: null, name: '', description: '' }); }}
        />
      </SettingsPageAction>

      {categoryOrder.items.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">{t('settings.knowledgebase.noCategories')}</p>
      ) : (
        <div ref={categoryList.ref} className="space-y-9">
          {categoryOrder.items.map((category, index) => (
            <CategoryGroup
              key={category.id}
              category={category}
              index={index}
              count={categoryOrder.items.length}
              isSettling={categoryList.isSettling}
              onMove={categoryOrder.move}
              onEdit={(edited) => { setCategoryDraft({ opened: edited, name: edited.name, description: edited.description ?? '' }); }}
              onDelete={(deleted) => { void deleteCategory(deleted); }}
              onDeleteArticle={articleDeletion.requestDeletion}
            />
          ))}
        </div>
      )}

      {categoryDraft !== null && (
        <CategoryDialog
          draft={categoryDraft}
          isSaving={createCategoryMutation.isPending || updateCategoryMutation.isPending}
          onChange={setCategoryDraft}
          onSubmit={() => { saveCategory(categoryDraft); }}
          onClose={() => { setCategoryDraft(null); }}
        />
      )}

      {articleDeletion.dialog}
      {confirmation.dialog}
    </SettingsDndProvider>
  );
}
