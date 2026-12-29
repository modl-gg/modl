import React from 'react';
import { useTranslation } from 'react-i18next';
import { useRoute, Link } from 'wouter';
import PageContainer from '@/components/ui/PageContainer';
import ArticleDisplay from '@/features/knowledgebase/ArticleDisplay';
import { usePublicKnowledgebaseArticle } from '@/features/knowledgebase/knowledgebase';
import { usePageName } from '@/lib/navigation/use-page-name';
import { useHomepageEnabled } from '@/app/use-public-settings';
import { PUBLIC_HOME_PATH } from '@/app/routes/home-path';
import { describeError } from '@/api/http-error';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';

const ArticleDetailPage: React.FC = () => {
  const { t } = useTranslation();
  const [, params] = useRoute("/article/:articleSlug");
  const articleQuery = usePublicKnowledgebaseArticle(params?.articleSlug);
  const homepageEnabled = useHomepageEnabled();
  usePageName(articleQuery.data?.title ?? null);

  if (articleQuery.isPending) {
    return (
      <PageContainer>
        <div className="flex justify-center py-16" role="status" aria-label={t('article.loading')}>
          <LoadingSpinner className="h-6 w-6 text-primary" />
        </div>
      </PageContainer>
    );
  }

  if (articleQuery.isLoadingError) {
    const message = describeError(articleQuery.error, t('article.loadFailed'));
    return (
      <PageContainer>
        <LoadFailure className="py-16" message={t('article.error', { message })} onRetry={() => { void articleQuery.refetch(); }} />
      </PageContainer>
    );
  }

  const article = articleQuery.data;
  if (article === null) {
    return <PageContainer><p className="py-16 text-center text-sm text-muted-foreground">{t('article.notFound')}</p></PageContainer>;
  }

  return (
    <PageContainer>
      <div className="mx-auto max-w-3xl">
        {homepageEnabled && (
          <div className="mb-6">
            <Link data-modl="back-link" href={PUBLIC_HOME_PATH} className="text-sm text-muted-foreground hover:text-foreground hover:underline">{t('article.backToHome')}</Link>
          </div>
        )}

        <ArticleDisplay title={article.title} content={article.content} updatedAt={article.updatedAt} />
      </div>
    </PageContainer>
  );
};

export default ArticleDetailPage;
