import { useTranslation } from 'react-i18next';
import { useUpdateProfile, type ProfileChanges } from '@/features/auth/account';
import { useAuth } from '@/app/session/use-auth';
import { resolveLanguage } from '@/lib/languages';
import { profileRejectionKey } from '@/features/auth/auth-errors';
import { isValidDisplayName } from '@/features/auth/display-name';
import { apiErrorCode } from '@/api/http-error';
import { usePublicSettings } from '@/app/use-public-settings';
import { DEFAULT_DATE_FORMAT } from '@/lib/time/date-utils';
import { useSettingsDraft } from '../save/use-settings-draft';

export interface ProfilePreferences {
  username: string;
  language: string;
  dateFormat: string;
}

const NO_PREFERENCES: ProfilePreferences = { username: '', language: '', dateFormat: DEFAULT_DATE_FORMAT };

function changedPreferences(next: ProfilePreferences, saved: ProfilePreferences): ProfileChanges {
  const changes: ProfileChanges = {};
  if (next.username !== saved.username) changes.username = next.username.trim();
  if (next.language !== saved.language) changes.language = next.language;
  if (next.dateFormat !== saved.dateFormat) changes.dateFormat = next.dateFormat;
  return changes;
}

function samePreferences(preferences: ProfilePreferences): ProfilePreferences {
  return preferences;
}

export function useProfilePreferencesDraft() {
  const { t } = useTranslation();
  const { user } = useAuth();
  const { data: publicSettings } = usePublicSettings();
  const updateProfile = useUpdateProfile();
  const loaded: ProfilePreferences | undefined = user === null ? undefined : {
    username: user.username,
    language: resolveLanguage(user.language, publicSettings?.defaultLanguage),
    dateFormat: user.dateFormat,
  };

  return useSettingsDraft({
    snapshot: loaded,
    fallback: NO_PREFERENCES,
    valueOf: samePreferences,
    isValid: (preferences) => isValidDisplayName(preferences.username),
    describeRejection: (error) => {
      const key = profileRejectionKey(apiErrorCode(error));
      return key === null ? null : t(key);
    },
    save: async (preferences, saved) => {
      await updateProfile.mutateAsync(changedPreferences(preferences, saved));
      return { ...preferences, username: preferences.username.trim() };
    },
  });
}
