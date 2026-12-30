import { useId, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { describeError } from '@/api/http-error';
import { cn } from '@/lib/utils';
import { failedLoad, isSettingsLoadReady, type SettingsLoad } from './settings-load';

export const FIELD_WIDTH = {
  number: 'max-w-40',
  short: 'max-w-xs',
  text: 'max-w-md',
  wide: 'max-w-2xl',
} as const;

export function SettingsSections({ children }: { children: ReactNode }) {
  return <div className="divide-y [&>*]:py-6 [&>*:first-child]:pt-0 [&>*:last-child]:pb-0">{children}</div>;
}

interface SettingsSectionProps {
  title?: string;
  hint?: string | undefined;
  action?: ReactNode;
  className?: string;
  children: ReactNode;
}

export function SettingsSection({ title, hint, action, className, children }: SettingsSectionProps) {
  const titleId = useId();
  return (
    <section className={cn('space-y-5', className)} aria-labelledby={title === undefined ? undefined : titleId}>
      {title !== undefined && (
        <div className="flex items-center justify-between gap-4">
          <h3 id={titleId} className="text-label font-semibold">{title}</h3>
          {action}
        </div>
      )}
      {hint !== undefined && <p className="text-label text-muted-foreground">{hint}</p>}
      {children}
    </section>
  );
}

export function SettingsLoading() {
  return (
    <div className="flex justify-center py-8">
      <LoadingSpinner className="h-6 w-6 text-muted-foreground" />
    </div>
  );
}

interface SettingsLoadPlaceholderProps {
  loads: readonly SettingsLoad[];
  failureMessage?: string | undefined;
}

export function SettingsLoadPlaceholder({ loads, failureMessage }: SettingsLoadPlaceholderProps) {
  const { t } = useTranslation();
  const failed = failedLoad(loads);
  if (failed === undefined) return <SettingsLoading />;
  return (
    <LoadFailure
      message={failureMessage ?? describeError(failed.error, t('common.unknownError'))}
      retrying={failed.isFetching}
      onRetry={() => { void failed.refetch(); }}
    />
  );
}

interface SettingsLoadGateProps extends SettingsLoadPlaceholderProps {
  children: ReactNode;
}

export function SettingsLoadGate({ loads, failureMessage, children }: SettingsLoadGateProps) {
  if (!isSettingsLoadReady(loads)) return <SettingsLoadPlaceholder loads={loads} failureMessage={failureMessage} />;
  return <>{children}</>;
}
