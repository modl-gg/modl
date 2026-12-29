import { useMemo, useState, type ReactNode } from 'react';
import { useLocation } from 'wouter';
import { PublicFooterSlotProvider } from '@/app/shell/PublicFooterSlot';
import { PageEndSourceCodeLink } from '@/app/SourceCodeLink';
import { usePublicSettings } from '@/app/use-public-settings';
import {
  useCustomStylesheet,
  useDocumentStyleRules,
  usePublicColorScheme,
  usePublicFont,
  usePublicTheme,
} from '@/features/public-theme/use-public-theme';
import { publicThemeRules } from '@/features/public-theme/public-theme';
import { publicPageOf, type PublicPageId } from '@/app/routes/routes';

const SCREEN_PAGES_FILL_ABOVE_LINK = '[&>.min-h-screen]:min-h-0 [&>.min-h-screen]:flex-1';

function ThemedPublicMain({ page, children }: { page: PublicPageId; children: ReactNode }) {
  const theme = usePublicTheme();
  const { scheme } = usePublicColorScheme();
  const customCssRevision = usePublicSettings().data?.customCssRevision ?? '';
  const rules = useMemo(() => publicThemeRules(theme, scheme), [theme, scheme]);
  const [footerSlot, setFooterSlot] = useState<HTMLDivElement | null>(null);

  useDocumentStyleRules(rules);
  usePublicFont(theme.font);
  useCustomStylesheet(customCssRevision);

  return (
    <main data-modl="page" data-modl-page={page} className="flex min-h-dvh flex-col bg-background">
      <div className={`flex flex-1 flex-col ${SCREEN_PAGES_FILL_ABOVE_LINK}`}>
        <PublicFooterSlotProvider slot={footerSlot}>{children}</PublicFooterSlotProvider>
      </div>
      <footer data-modl="footer">
        <div ref={setFooterSlot} className="contents" />
        <PageEndSourceCodeLink />
      </footer>
    </main>
  );
}

export function PublicMain({ children }: { children: ReactNode }) {
  const [location] = useLocation();
  const page = publicPageOf(location);
  if (page !== null) {
    return <ThemedPublicMain page={page}>{children}</ThemedPublicMain>;
  }
  return (
    <main className="flex min-h-dvh flex-col bg-background">
      <div className={`flex flex-1 flex-col ${SCREEN_PAGES_FILL_ABOVE_LINK}`}>{children}</div>
      <PageEndSourceCodeLink />
    </main>
  );
}
