import { useTranslation } from 'react-i18next';
import { FooterLinkIcon } from '@/features/homepage/FooterLinkIcon';
import { usePublicHomepage, type FooterLink } from '@/features/homepage/homepage-settings';
import { usePublicSettings } from '@/app/use-public-settings';
import { cn, safeExternalHref } from '@/lib/utils';

interface SafeFooterLink extends FooterLink {
  key: string;
  href: string;
}

function safeLinks(links: readonly FooterLink[]): SafeFooterLink[] {
  const seen = new Set<string>();
  return links.flatMap((link) => {
    const href = safeExternalHref(link.url);
    const key = `${link.kind} ${link.label} ${href ?? ''}`;
    if (href === undefined || href.startsWith('/') || seen.has(key)) return [];
    seen.add(key);
    return [{ ...link, key, href }];
  });
}

export function HomeFooter() {
  const { t } = useTranslation();
  const serverName = usePublicSettings().data?.serverDisplayName ?? '';
  const links = safeLinks(usePublicHomepage().data?.footerLinks ?? []);
  if (links.length === 0) return null;

  return (
    <div className="mx-auto w-full max-w-[960px] px-4 pt-12">
      <div className={cn('flex flex-col-reverse items-center gap-4 border-t border-border/60 pt-6 sm:flex-row', serverName === '' ? 'justify-center' : 'sm:justify-between')}>
        {serverName !== '' && <p data-modl="footer-name" className="max-w-full wrap-anywhere text-center text-sm text-muted-foreground">{serverName}</p>}
        <nav aria-label={t('home.footerLinks')} className="max-w-full">
          <ul className="flex flex-wrap items-center justify-center gap-x-6 gap-y-2">
            {links.map((link) => (
              <li key={link.key} className="flex min-w-0 max-w-full">
                <a
                  data-modl="footer-link"
                  href={link.href}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex min-w-0 items-center gap-2 rounded-sm text-sm text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  <FooterLinkIcon kind={link.kind} />
                  <span className="min-w-0 wrap-anywhere">{link.label}</span>
                </a>
              </li>
            ))}
          </ul>
        </nav>
      </div>
    </div>
  );
}
