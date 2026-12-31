import { useTranslation } from 'react-i18next';
import { ChevronRight, MessageCircle } from 'lucide-react';
import { BrandLogo } from '@/app/BrandLogo';
import { HOME_ROW_ACTION_CLASS, HOME_ROW_CHEVRON_CLASS, HOME_ROW_CLASS, HomeRowBody } from '@/features/homepage/HomeRow';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { usePublicFont } from '@/features/public-theme/use-public-theme';
import { publicBackdropStyle, publicThemeVariables, type ColorScheme, type PublicTheme } from '@/features/public-theme/public-theme';
import { cn } from '@/lib/utils';

const PREVIEW_SCHEMES: readonly ColorScheme[] = ['light', 'dark'];

function PreviewPane({ theme, scheme }: { theme: PublicTheme; scheme: ColorScheme }) {
  const { t } = useTranslation();
  return (
    <div
      inert
      className={cn(scheme, 'space-y-4 overflow-hidden rounded-lg border bg-background p-6 font-sans text-foreground')}
      style={{ ...publicThemeVariables(theme, scheme), ...publicBackdropStyle(theme) }}
    >
      <div className="mx-auto h-14 w-14">
        <BrandLogo icon="homepage" wordmarkClassName="flex h-full w-full items-center justify-center text-xl" imageClassName="h-full w-full object-contain" />
      </div>
      <Input type="search" placeholder={t('home.searchPlaceholder')} aria-label={t('home.searchPlaceholder')} />
      <div className={HOME_ROW_CLASS}>
        <div className={HOME_ROW_ACTION_CLASS}>
          <HomeRowBody
            icon={MessageCircle}
            title={t('home.defaults.contactTitle')}
            description={t('home.defaults.contactDesc')}
            accent={theme.accentColor !== ''}
            trailing={<ChevronRight className={HOME_ROW_CHEVRON_CLASS} aria-hidden="true" />}
          />
        </div>
      </div>
      <Button type="button" className="w-full">{t('submitTicket.submitTicket')}</Button>
    </div>
  );
}

export function PublicThemePreview({ theme }: { theme: PublicTheme }) {
  usePublicFont(theme.font);
  return (
    <div className="grid gap-4 md:grid-cols-2">
      {PREVIEW_SCHEMES.map((scheme) => <PreviewPane key={scheme} theme={theme} scheme={scheme} />)}
    </div>
  );
}
