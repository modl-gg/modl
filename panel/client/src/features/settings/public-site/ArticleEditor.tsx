import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Redirect } from 'wouter';
import { apiErrorCode } from '@/api/http-error';
import { refusalText } from '@/api/refusal-messages';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { TrashSolid } from '@/components/ui/solid-icons';
import {
  ARTICLE_CHANGED_CODE,
  useCreateKnowledgebaseArticle,
  useKnowledgebaseCategories,
  usePanelKnowledgebaseArticle,
  useUpdateKnowledgebaseArticle,
  type KnowledgebaseArticleFields,
} from '@/features/knowledgebase/knowledgebase';
import type { KnowledgebaseArticle, KnowledgebaseArticleStub, KnowledgebaseCategory } from '@/features/knowledgebase/knowledgebase-types';
import MarkdownEditor from '@/features/markdown/MarkdownEditor';
import { KNOWLEDGEBASE_LIMITS } from '@/features/settings/limits';
import { settingsItemPath, settingsPagePath } from '@/features/settings/settings-access';
import type { SettingsItemProps } from '@/features/settings/settings-pages';
import { SwitchRow } from '../layout/SettingFields';
import { SettingsPageAction, SettingsPageActionButton, SettingsPageFrame } from '../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { SettingsSaveScope } from '../save/SettingsSaveScope';
import { useSettingsDraft } from '../save/use-settings-draft';
import { openedArticle } from './article-item';
import { useArticleDeletion } from './use-article-deletion';

const LIST_PATH = settingsPagePath('knowledgebase');
const NEW_ARTICLE: KnowledgebaseArticleFields = { title: '', content: '', isVisible: true };

function fieldsOf({ title, content, isVisible }: KnowledgebaseArticleFields): KnowledgebaseArticleFields {
  return { title, content, isVisible };
}

function isComplete({ title, content }: KnowledgebaseArticleFields): boolean {
  return title.trim() !== '' && content.trim() !== '' && Array.from(content).length <= KNOWLEDGEBASE_LIMITS.articleContentLength;
}

interface ArticleFieldsProps {
  value: KnowledgebaseArticleFields;
  disabled?: boolean;
  onChange: (update: (value: KnowledgebaseArticleFields) => KnowledgebaseArticleFields) => void;
  onUploadingChange: (uploading: boolean) => void;
}

function ArticleFields({ value, disabled = false, onChange, onUploadingChange }: ArticleFieldsProps) {
  const { t } = useTranslation();
  const id = useId();
  return (
    <fieldset disabled={disabled} className="min-w-0 space-y-6">
      <Field label={t('settings.knowledgebase.articleTitle')}>
        {(control) => (
          <Input
            {...control}
            value={value.title}
            maxLength={KNOWLEDGEBASE_LIMITS.articleTitleLength}
            onChange={(event) => {
              const title = event.target.value;
              onChange((current) => ({ ...current, title }));
            }}
          />
        )}
      </Field>
      <SwitchRow
        id={`${id}-visible`}
        label={t('settings.knowledgebase.visibleToUsers')}
        checked={value.isVisible}
        onChange={(isVisible) => { onChange((current) => ({ ...current, isVisible })); }}
      />
      <MarkdownEditor
        value={value.content}
        maxLength={KNOWLEDGEBASE_LIMITS.articleContentLength}
        uploadType="article"
        onChange={(content) => { onChange((current) => ({ ...current, content })); }}
        onUploadingChange={onUploadingChange}
      />
    </fieldset>
  );
}

interface NewArticleFormProps {
  categoryId: string;
  onCreated: (articleId: string) => void;
}

function NewArticleForm({ categoryId, onCreated }: NewArticleFormProps) {
  const { t } = useTranslation();
  const createArticle = useCreateKnowledgebaseArticle();
  const [uploading, setUploading] = useState(false);
  const draft = useSettingsDraft({
    snapshot: NEW_ARTICLE,
    fallback: NEW_ARTICLE,
    valueOf: fieldsOf,
    save: async (fields) => {
      const created = await createArticle.mutateAsync({ categoryId, ...fields });
      onCreated(created.id);
      return NEW_ARTICLE;
    },
    isValid: (fields) => !uploading && isComplete(fields),
    describeRejection: (error) => refusalText(error, t, t('settings.knowledgebase.articleCreateFailed')),
  });

  return (
    <ArticleFields
      value={draft.value}
      disabled={createArticle.isPending}
      onChange={draft.update}
      onUploadingChange={setUploading}
    />
  );
}

interface ArticleFormProps {
  article: KnowledgebaseArticle;
  onDeleted: () => void;
}

function ArticleForm({ article, onDeleted }: ArticleFormProps) {
  const { t } = useTranslation();
  const updateArticle = useUpdateKnowledgebaseArticle();
  const deletion = useArticleDeletion(onDeleted);
  const [uploading, setUploading] = useState(false);
  const draft = useSettingsDraft({
    snapshot: article,
    fallback: fieldsOf(article),
    valueOf: fieldsOf,
    save: async (edited, opened) => updateArticle.mutateAsync({ opened, edited }),
    isValid: (fields) => !uploading && isComplete(fields),
    describeRejection: (error) => (apiErrorCode(error) === ARTICLE_CHANGED_CODE
      ? null
      : refusalText(error, t, t('settings.knowledgebase.articleUpdateFailed'))),
  });

  return (
    <>
      <SettingsPageAction>
        <SettingsPageActionButton
          icon={TrashSolid}
          label={t('settings.knowledgebase.deleteArticleTitle')}
          destructive
          disabled={deletion.isDeleting}
          onClick={() => { deletion.requestDeletion(article); }}
        />
      </SettingsPageAction>
      <ArticleFields value={draft.value} onChange={draft.update} onUploadingChange={setUploading} />
      {deletion.dialog}
    </>
  );
}

interface SavedArticleProps {
  stub: KnowledgebaseArticleStub;
  onDeleted: () => void;
}

function SavedArticle({ stub, onDeleted }: SavedArticleProps) {
  const { t } = useTranslation();
  const article = usePanelKnowledgebaseArticle(stub);
  if (article.data === undefined) {
    return <SettingsLoadPlaceholder loads={[article]} failureMessage={t('settings.knowledgebase.articleLoadFailed')} />;
  }
  return <ArticleForm article={article.data} onDeleted={onDeleted} />;
}

interface OpenedArticleEditorProps {
  item: string;
  categories: readonly KnowledgebaseCategory[];
}

function OpenedArticleEditor({ item, categories }: OpenedArticleEditorProps) {
  const { t } = useTranslation();
  const [opened] = useState(() => openedArticle(item, categories));
  const [nextPath, setNextPath] = useState<string | null>(null);

  if (opened === null || nextPath !== null) return <Redirect to={nextPath ?? LIST_PATH} replace />;

  const latest = openedArticle(item, categories) ?? opened;
  return (
    <SettingsPageFrame title={latest.kind === 'saved' ? latest.article.title : t('settings.knowledgebase.addArticle')} back={LIST_PATH} canModify>
      <SettingsSaveScope>
        {opened.kind === 'saved'
          ? <SavedArticle stub={opened.article} onDeleted={() => { setNextPath(LIST_PATH); }} />
          : <NewArticleForm categoryId={opened.categoryId} onCreated={(id) => { setNextPath(settingsItemPath('knowledgebase', id)); }} />}
      </SettingsSaveScope>
    </SettingsPageFrame>
  );
}

export default function ArticleEditor({ item, canModify }: SettingsItemProps) {
  const { t } = useTranslation();
  const categories = useKnowledgebaseCategories();

  if (!canModify) return <Redirect to={LIST_PATH} replace />;
  if (categories.data === undefined) {
    return <SettingsLoadPlaceholder loads={[categories]} failureMessage={t('settings.knowledgebase.loadFailed')} />;
  }
  return <OpenedArticleEditor item={item} categories={categories.data} />;
}
