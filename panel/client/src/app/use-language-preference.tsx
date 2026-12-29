import { useEffect, useState } from 'react';
import i18n from '@/lib/i18n';
import { useAuth } from '@/app/session/use-auth';
import { usePublicSettings } from '@/app/use-public-settings';
import { resolveLanguage } from '@/lib/languages';
import { chooseDateFormat, DEFAULT_DATE_FORMAT } from '@/lib/time/date-utils';

export function useLanguagePreference(): boolean {
  const { user, isLoading: isLoadingUser } = useAuth();
  const { data: publicSettings, isLoading: isLoadingSettings } = usePublicSettings();
  const [initialLanguageApplied, setInitialLanguageApplied] = useState(false);

  const preferencesKnown = !isLoadingUser && !isLoadingSettings;
  const dateFormat = user?.dateFormat ?? DEFAULT_DATE_FORMAT;
  const resolved = resolveLanguage(user?.language, publicSettings?.defaultLanguage);
  const resolvedLanguageActive = preferencesKnown && resolved === i18n.language;

  if (resolvedLanguageActive && !initialLanguageApplied) {
    setInitialLanguageApplied(true);
  }

  useEffect(() => {
    if (preferencesKnown) chooseDateFormat(dateFormat, resolved);
  }, [preferencesKnown, dateFormat, resolved]);

  useEffect(() => {
    if (!preferencesKnown || resolved === i18n.language) return;
    let cancelled = false;
    const markApplied = () => {
      if (!cancelled) setInitialLanguageApplied(true);
    };
    i18n.changeLanguage(resolved).then(markApplied, markApplied);
    return () => {
      cancelled = true;
    };
  }, [preferencesKnown, resolved]);

  return initialLanguageApplied || resolvedLanguageActive;
}
