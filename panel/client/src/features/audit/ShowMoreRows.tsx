import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';

interface PagedQuery {
  readonly hasNextPage: boolean;
  readonly isFetchingNextPage: boolean;
  readonly isFetchNextPageError: boolean;
  readonly fetchNextPage: () => Promise<unknown>;
}

export function ShowMoreRows({ query }: { query: PagedQuery }) {
  const { t } = useTranslation();
  const { hasNextPage, isFetchingNextPage, isFetchNextPageError, fetchNextPage } = query;
  if (!hasNextPage) return null;
  return (
    <div className="flex flex-col items-center gap-2 pt-4">
      {isFetchNextPageError && <p role="alert" className="text-sm text-destructive-text">{t('common.unknownError')}</p>}
      <Button variant="secondary" size="sm" disabled={isFetchingNextPage} onClick={() => { void fetchNextPage(); }}>
        {isFetchingNextPage && <Loader2 className="h-4 w-4 animate-spin" />}
        {isFetchNextPageError ? t('common.retry') : t('common.showMore')}
      </Button>
    </div>
  );
}
