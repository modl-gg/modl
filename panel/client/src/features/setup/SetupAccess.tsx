import { type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Redirect } from 'wouter';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Notice } from '@/components/ui/Notice';
import { useSetupStatus } from '@/features/setup/setup';
import { useHomePath } from '@/app/routes/use-home-path';
import { ClaimForm } from './ClaimForm';
import { OwnerSignInForm } from './OwnerSignInForm';

function SetupAccessCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="min-h-screen flex items-center justify-center bg-background p-4">
      <Card className="w-full max-w-md shadow-card">
        <CardHeader>
          <CardTitle>
            <h1>{title}</h1>
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">{children}</CardContent>
      </Card>
    </div>
  );
}

export function SetupAccessLoading() {
  const { t } = useTranslation();

  return (
    <SetupAccessCard title={t('pages.setup.title')}>
      <div className="flex justify-center py-6">
        <LoadingSpinner className="h-6 w-6 text-primary" />
      </div>
    </SetupAccessCard>
  );
}

export function SetupAccess() {
  const { t } = useTranslation();
  const { data: status, isLoading, isLoadingError, refetch } = useSetupStatus();
  const homePath = useHomePath();

  if (isLoading) return <SetupAccessLoading />;

  if (isLoadingError || status === undefined) {
    return (
      <SetupAccessCard title={t('pages.setup.title')}>
        <Notice variant="error" announce>{t('pages.setup.statusFailed')}</Notice>
        <Button type="button" variant="secondary" className="w-full" onClick={() => { void refetch(); }}>
          {t('common.retry')}
        </Button>
      </SetupAccessCard>
    );
  }

  switch (status.phase) {
    case 'ready':
      return <Redirect to={homePath} replace />;
    case 'unclaimed':
      return <ClaimForm />;
    case 'owner-sign-in':
      return <OwnerSignInForm />;
  }
}
