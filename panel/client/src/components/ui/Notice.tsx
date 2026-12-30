import { type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { AlertCircle, AlertTriangle, CheckCircle2, Info, X, type LucideIcon } from 'lucide-react';
import { announcementRole, type AnnouncementVariant } from '@/components/ui/announcement-role';
import { isRenderable } from '@/components/ui/renderable';
import { cn } from '@/lib/utils';

const ICONS: Record<AnnouncementVariant, { icon: LucideIcon; className: string }> = {
  info: { icon: Info, className: 'text-info' },
  success: { icon: CheckCircle2, className: 'text-success' },
  warning: { icon: AlertTriangle, className: 'text-warning' },
  error: { icon: AlertCircle, className: 'text-destructive-text' },
};

const FIRST_LINE_CLASSES = 'flex h-lh shrink-0 items-center';

export interface NoticeProps {
  variant?: AnnouncementVariant;
  title?: string;
  children?: ReactNode;
  action?: ReactNode;
  className?: string;
  announce?: boolean;
  onDismiss?: (() => void) | undefined;
}

export function Notice({ variant = 'info', title, children, action, className, announce = false, onDismiss }: NoticeProps) {
  const { t } = useTranslation();
  const { icon: Icon, className: iconClassName } = ICONS[variant];
  return (
    <div role={announcementRole(variant, announce)} className={cn('flex items-start gap-2.5 rounded-md bg-field px-3 py-2.5 text-sm text-foreground', className)}>
      <span className={cn(FIRST_LINE_CLASSES, iconClassName)}><Icon className="h-4 w-4" aria-hidden="true" /></span>
      <div className="min-w-0 flex-1 wrap-anywhere">
        {title && <div className="font-medium">{title}</div>}
        {isRenderable(children) && <div className={cn(title && 'mt-1')}>{children}</div>}
        {isRenderable(action) && <div className="mt-3">{action}</div>}
      </div>
      {onDismiss !== undefined && (
        <span className={FIRST_LINE_CLASSES}>
          <button
            type="button"
            onClick={onDismiss}
            aria-label={t('ui.dismiss')}
            className="rounded-md p-1 text-muted-foreground hover:text-foreground focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </span>
      )}
    </div>
  );
}
