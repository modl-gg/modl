import { useCallback, useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { GroupCard, GroupRows } from '@/components/ui/GroupList';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import MarkdownEditor from '@/features/markdown/MarkdownEditor';
import { Switch } from '@/components/ui/Switch';
import {
  fetchPanelKnowledgebaseArticle,
  useCreateKnowledgebaseArticle,
  useCreateKnowledgebaseCategory,
  useDeleteKnowledgebaseArticle,
  useDeleteKnowledgebaseCategory,
  useKnowledgebaseCategories,
  useReorderKnowledgebaseArticles,
  useReorderKnowledgebaseCategories,
  useUpdateKnowledgebaseArticle,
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
import type { KnowledgebaseArticle, KnowledgebaseArticleStub, KnowledgebaseCategory } from '@/features/knowledgebase/knowledgebase-types';
import ArticleListItem from './ArticleListItem';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { SettingsDndProvider } from '../save/SettingsDndProvider';
import { useSavedOrder } from '../save/use-saved-order';

const CATEGORY_DRAG_TYPE = 'category';

const NO_CATEGORIES: readonly KnowledgebaseCategory[] = [];

interface ArticleDraft {
  categoryId: string;
  opened: KnowledgebaseArticle | null;
  title: string;
  content: string;
  isVisible: boolean;
}

interface CategoryDraft {
  opened: KnowledgebaseCategory | null;
  name: string;
  description: string;
}

function isArticleContentAccepted(content: string): boolean {
  return content.trim() !== '' && Array.from(content).length <= KNOWLEDGEBASE_LIMITS.articleContentLength;
}

function isArticleDraftValid(draft: ArticleDraft): boolean {
  return draft.title.trim() !== '' && isArticleContentAccepted(draft.content);
}

function useKnowledgebaseFailureToast() {
  const { t } = useTranslation();

  return useCallback((error: unknown, fallbackKey: string) => {
    toast({ title: t('toast.error'), description: refusalText(error, t, t(fallbackKey)), variant: 'destructive' });
  }, [t]);
}

interface CategoryItemProps {
  category: KnowledgebaseCategory;
  index: number;
  count: number;
  loadingArticleId: string | null;
  isSettling: () => boolean;
  onMove: (dragIndex: number, hoverIndex: number) => void;
  onEdit: (category: KnowledgebaseCategory) => void;
  onDelete: (category: KnowledgebaseCategory) => void;
  onAddArticle: (categoryId: string) => void;
  onEditArticle: (article: KnowledgebaseArticleStub) => void;
  onDeleteArticle: (article: KnowledgebaseArticleStub) => void;
}

function CategoryItem({
  category,
  index,
  count,
  loadingArticleId,
  isSettling,
  onMove,
  onEdit,
  onDelete,
  onAddArticle,
  onEditArticle,
  onDeleteArticle,
}: CategoryItemProps) {
  const { t } = useTranslation();
  const { mutateAsync: reorderArticles } = useReorderKnowledgebaseArticles();
  const canModify = useSettingsPageCanModify();
  const sortable = useSortable<HTMLDivElement>({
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
    <GroupCard
      ref={sortable.ref}
      headingLevel={3}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={category.name}
      description={category.description}
      actions={canModify && (
        <>
          <IconAction icon={Plus} label={t('settings.knowledgebase.addArticle')} onClick={() => { onAddArticle(category.id); }} />
          <IconAction icon={Pencil} label={t('settings.knowledgebase.editCategory')} onClick={() => { onEdit(category); }} />
          <IconAction icon={Trash2} label={t('settings.knowledgebase.deleteCategoryTitle')} destructive onClick={() => { onDelete(category); }} />
        </>
      )}
    >
      {articleOrder.items.length > 0 && (
        <GroupRows ref={articleList.ref}>
          {articleOrder.items.map((article, articleIndex) => (
            <ArticleListItem
              key={article.id}
              article={article}
              index={articleIndex}
              count={articleOrder.items.length}
              editPending={loadingArticleId === article.id}
              categoryId={category.id}
              categoryName={category.name}
              isSettling={articleList.isSettling}
              onMove={articleOrder.move}
              onEdit={(edited) => { onEditArticle({ ...edited, categoryId: category.id }); }}
              onDelete={(deleted) => { onDeleteArticle({ ...deleted, categoryId: category.id }); }}
            />
          ))}
        </GroupRows>
      )}
    </GroupCard>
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
          <Button type="button" variant="outline" onClick={onClose}>{t('common.cancel')}</Button>
          <Button type="submit" form={formId} disabled={isSaving || draft.name.trim() === ''}>{t('common.save')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}

interface ArticleDialogProps {
  draft: ArticleDraft;
  isSaving: boolean;
  onChange: (update: (draft: ArticleDraft) => ArticleDraft) => void;
  onSubmit: () => void;
  onClose: () => void;
}

function ArticleDialog({ draft, isSaving, onChange, onSubmit, onClose }: ArticleDialogProps) {
  const { t } = useTranslation();
  const [isUploading, setIsUploading] = useState(false);
  const fieldId = useId();

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-h-[90dvh] max-w-3xl overflow-y-auto" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{draft.opened === null ? t('settings.knowledgebase.addArticle') : t('settings.knowledgebase.editArticle')}</DialogTitle>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-title`}>{t('settings.knowledgebase.articleTitle')}</Label>
            <Input id={`${fieldId}-title`} value={draft.title} maxLength={KNOWLEDGEBASE_LIMITS.articleTitleLength} onChange={(event) => {
              const title = event.target.value;
              onChange((current) => ({ ...current, title }));
            }} />
          </div>
          <div className="space-y-2">
            <span className="text-sm font-medium">{t('settings.knowledgebase.articleContent')}</span>
            <MarkdownEditor
              value={draft.content}
              maxLength={KNOWLEDGEBASE_LIMITS.articleContentLength}
              uploadType="article"
              onChange={(content) => { onChange((current) => ({ ...current, content })); }}
              onUploadingChange={setIsUploading}
            />
          </div>
          <div className="flex items-center gap-3">
            <Switch id={`${fieldId}-visible`} checked={draft.isVisible} onCheckedChange={(isVisible) => { onChange((current) => ({ ...current, isVisible })); }} />
            <Label htmlFor={`${fieldId}-visible`}>{t('settings.knowledgebase.visibleToUsers')}</Label>
          </div>
        </div>
        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>{t('common.cancel')}</Button>
          <Button type="button" onClick={onSubmit} disabled={isSaving || isUploading || !isArticleDraftValid(draft)}>{t('common.save')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}

export default function KnowledgebaseSettings() {
  const { t } = useTranslation();
  const [categoryDraft, setCategoryDraft] = useState<CategoryDraft | null>(null);
  const [articleDraft, setArticleDraft] = useState<ArticleDraft | null>(null);
  const [loadingArticleId, setLoadingArticleId] = useState<string | null>(null);
  const confirmation = useConfirmation();

  const categoriesLoad = useKnowledgebaseCategories();
  const categories = categoriesLoad.data;

  const createCategoryMutation = useCreateKnowledgebaseCategory();
  const updateCategoryMutation = useUpdateKnowledgebaseCategory();
  const deleteCategoryMutation = useDeleteKnowledgebaseCategory();
  const { mutateAsync: reorderCategories } = useReorderKnowledgebaseCategories();
  const categoryOrder = useSavedOrder(categories ?? NO_CATEGORIES, async (ordered) => reorderCategories(ordered.map((category) => category.id)));
  const categoryList = useFlipList<HTMLDivElement>(categoryOrder.items.map((category) => category.id));
  const createArticleMutation = useCreateKnowledgebaseArticle();
  const updateArticleMutation = useUpdateKnowledgebaseArticle();
  const deleteArticleMutation = useDeleteKnowledgebaseArticle();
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

  const openCreateArticle = (categoryId: string) => {
    setArticleDraft({ categoryId, opened: null, title: '', content: '', isVisible: true });
  };

  const editArticle = (stub: KnowledgebaseArticleStub) => {
    if (loadingArticleId !== null) return;
    setLoadingArticleId(stub.id);
    fetchPanelKnowledgebaseArticle(stub.categoryId, stub.id)
      .then((article) => {
        setArticleDraft({ categoryId: article.categoryId, opened: article, title: article.title, content: article.content, isVisible: article.isVisible });
      })
      .catch((error: unknown) => {
        toastFailure(error, 'settings.knowledgebase.articleLoadFailed');
      })
      .finally(() => {
        setLoadingArticleId(null);
      });
  };

  const saveArticle = (draft: ArticleDraft) => {
    if (!isArticleDraftValid(draft)) return;
    const { opened } = draft;
    const edited = { title: draft.title, content: draft.content, isVisible: draft.isVisible };
    const callbacks = (failureKey: string) => ({
      onSuccess: () => { setArticleDraft(null); },
      onError: (error: unknown) => { toastFailure(error, failureKey); },
    });
    if (opened === null) {
      createArticleMutation.mutate({ categoryId: draft.categoryId, ...edited }, callbacks('settings.knowledgebase.articleCreateFailed'));
      return;
    }
    if (sameValue({ title: opened.title, content: opened.content, isVisible: opened.isVisible }, edited)) {
      setArticleDraft(null);
      return;
    }
    updateArticleMutation.mutate({ opened, edited }, callbacks('settings.knowledgebase.articleUpdateFailed'));
  };

  const deleteArticle = async (article: KnowledgebaseArticleStub) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.knowledgebase.deleteArticleTitle'),
      description: t('settings.knowledgebase.deleteArticleConfirm', { title: article.title }),
      action: t('common.delete'),
      destructive: true,
    });
    if (!confirmed) return;
    deleteArticleMutation.mutate({ categoryId: article.categoryId, articleId: article.id }, {
      onError: (error) => { toastFailure(error, 'settings.knowledgebase.articleDeleteFailed'); },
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
        <div ref={categoryList.ref} className="space-y-3">
          {categoryOrder.items.map((category, index) => (
            <CategoryItem
              key={category.id}
              index={index}
              count={categoryOrder.items.length}
              loadingArticleId={loadingArticleId}
              category={category}
              isSettling={categoryList.isSettling}
              onMove={categoryOrder.move}
              onEdit={(edited) => { setCategoryDraft({ opened: edited, name: edited.name, description: edited.description ?? '' }); }}
              onDelete={(deleted) => { void deleteCategory(deleted); }}
              onAddArticle={openCreateArticle}
              onEditArticle={editArticle}
              onDeleteArticle={(article) => { void deleteArticle(article); }}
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

      {articleDraft !== null && (
        <ArticleDialog
          draft={articleDraft}
          isSaving={createArticleMutation.isPending || updateArticleMutation.isPending}
          onChange={(update) => { setArticleDraft((current) => (current === null ? null : update(current))); }}
          onSubmit={() => { saveArticle(articleDraft); }}
          onClose={() => { setArticleDraft(null); }}
        />
      )}

      {confirmation.dialog}
    </SettingsDndProvider>
  );
}
