import { useTranslation } from 'react-i18next';
import { refusalText } from '@/api/refusal-messages';
import { useDeleteKnowledgebaseArticle } from '@/features/knowledgebase/knowledgebase';
import type { KnowledgebaseArticleStub } from '@/features/knowledgebase/knowledgebase-types';
import { useConfirmedDeletion } from '../layout/use-confirmed-deletion';

export function useArticleDeletion(onDeleted?: () => void) {
  const { t } = useTranslation();
  const deleteArticle = useDeleteKnowledgebaseArticle();
  const deletion = useConfirmedDeletion<KnowledgebaseArticleStub>({
    request: ({ title }) => ({
      title: t('settings.knowledgebase.deleteArticleTitle'),
      description: t('settings.knowledgebase.deleteArticleConfirm', { title }),
    }),
    describeFailure: (error) => refusalText(error, t, t('settings.knowledgebase.articleDeleteFailed')),
    remove: async ({ categoryId, id }) => {
      await deleteArticle.mutateAsync({ categoryId, articleId: id });
      onDeleted?.();
    },
  });
  return { ...deletion, isDeleting: deleteArticle.isPending };
}
