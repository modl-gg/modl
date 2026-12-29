import type { ReactNode } from 'react';
import { useLocation } from 'wouter';
import { ThemeProvider } from 'next-themes';
import { usePublicColorScheme, useRememberOwnerColorScheme } from '@/features/public-theme/use-public-theme';
import { publicPageOf } from '@/app/routes/routes';

const THEME_SCRIPT_AS_DATA_BLOCK = { type: 'application/json' } as const;

export function AppThemeProvider({ children }: { children: ReactNode }) {
  const [location] = useLocation();
  const { scheme } = usePublicColorScheme();
  const forcedTheme = publicPageOf(location) === null ? undefined : scheme;
  useRememberOwnerColorScheme();

  return (
    <ThemeProvider attribute="class" defaultTheme="system" enableSystem forcedTheme={forcedTheme} scriptProps={THEME_SCRIPT_AS_DATA_BLOCK}>
      {children}
    </ThemeProvider>
  );
}
