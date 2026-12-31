import { createContext, use, useEffect, useMemo, useState, type ComponentProps, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { useTranslation } from 'react-i18next';
import { Link } from 'wouter';
import { ArrowLeft } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { WikiHelpLink } from '@/components/ui/WikiHelpLink';
import type { WikiLink } from '@/lib/wiki-links';

interface PageFrame {
  actionSlot: HTMLElement | null;
  destructiveSlot: HTMLElement | null;
  canModify: boolean;
}

const PageFrameContext = createContext<PageFrame | undefined>(undefined);

function usePageFrame(): PageFrame {
  const frame = use(PageFrameContext);
  if (frame === undefined) throw new Error('SettingsPageAction must be rendered inside a SettingsPageFrame');
  return frame;
}

interface SettingsPageFrameProps {
  title: string;
  help?: WikiLink | undefined;
  back?: string;
  canModify: boolean;
  children: ReactNode;
}

export function SettingsPageFrame({ title, help, back, canModify, children }: SettingsPageFrameProps) {
  const { t } = useTranslation();
  const [actionSlot, setActionSlot] = useState<HTMLDivElement | null>(null);
  const [destructiveSlot, setDestructiveSlot] = useState<HTMLDivElement | null>(null);
  const frame = useMemo(() => ({ actionSlot, destructiveSlot, canModify }), [actionSlot, destructiveSlot, canModify]);

  useEffect(() => {
    window.scrollTo(0, 0);
  }, []);

  return (
    <>
      <div className="mb-6 flex min-h-9 items-center justify-between gap-4">
        <div className="flex min-w-0 items-center gap-1">
          {back !== undefined && (
            <Button variant="ghost" size="icon" className="-ml-2.5 h-9 w-9 shrink-0" asChild>
              <Link href={back} aria-label={t('common.back')}><ArrowLeft aria-hidden="true" /></Link>
            </Button>
          )}
          <h2 className="min-w-0 break-words text-xl font-semibold">{title}</h2>
          {help !== undefined && <WikiHelpLink link={help} />}
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <div ref={setActionSlot} className="contents" />
          <div ref={setDestructiveSlot} className="contents" />
        </div>
      </div>
      {!canModify && <p className="mb-6 text-label text-muted-foreground">{t('settings.needs.viewOnly')}</p>}
      <PageFrameContext value={frame}>{children}</PageFrameContext>
    </>
  );
}

export function useSettingsPageCanModify(): boolean {
  return usePageFrame().canModify;
}

interface SettingsPageActionProps {
  children: ReactNode;
  requiresModify?: boolean;
  destructive?: boolean;
}

export function SettingsPageAction({ children, requiresModify = true, destructive = false }: SettingsPageActionProps) {
  const { actionSlot, destructiveSlot, canModify } = usePageFrame();
  const slot = destructive ? destructiveSlot : actionSlot;
  if (slot === null || (requiresModify && !canModify)) return null;
  return createPortal(children, slot);
}

export function SettingsPageActionButton(props: Omit<ComponentProps<typeof IconAction>, 'variant'>) {
  return <IconAction variant="secondary" {...props} />;
}
