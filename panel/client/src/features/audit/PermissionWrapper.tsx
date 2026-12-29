import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { usePermissions } from '@/app/session/use-permissions';

interface PermissionWrapperProps {
  children: ReactNode;
  permissions?: readonly string[];
  match?: 'all' | 'any';
  fallback?: ReactNode;
}

export function PermissionWrapper({
  children,
  permissions = [],
  match = 'all',
  fallback = null
}: PermissionWrapperProps) {
  const { t } = useTranslation();
  const { hasAllPermissions, hasAnyPermission, isPermissionsLoading, isPermissionsError, retryPermissions } = usePermissions();

  if (permissions.length === 0) return <>{children}</>;

  if (isPermissionsError) {
    return <LoadFailure message={t('common.unknownError')} onRetry={retryPermissions} />;
  }

  if (isPermissionsLoading) {
    return (
      <div className="flex items-center justify-center py-8">
        <LoadingSpinner className="h-6 w-6 text-muted-foreground" />
      </div>
    );
  }

  const granted = match === 'all' ? hasAllPermissions(permissions) : hasAnyPermission(permissions);
  return granted ? <>{children}</> : <>{fallback}</>;
}
