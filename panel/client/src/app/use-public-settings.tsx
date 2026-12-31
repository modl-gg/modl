import { useQuery } from '@tanstack/react-query';
import { PublicSettingsResponseSchema } from '@proto/modl/v1/settings_pb.ts';
import { protoFetch } from '@/api/proto-fetch';
import { toPublishedTicketForms, type PublishedTicketForms } from '@/features/ticket/ticket-forms';
import { toSignInMethod, type SignInMethodId } from '@/features/auth/sign-in';
import { PUBLIC_SETTINGS_PATH, PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries';
import type { PublicTheme } from '@/features/public-theme/public-theme';
import { toPublicTheme } from '@/features/public-theme/use-public-theme-settings';
import { GATES_ITS_OBSERVERS, RATE_LIMIT_AWARE_RETRY } from '@/api/query-retry';
import { canUsePasskeysAt, currentPageAddress } from '@/features/auth/second-factor/passkeys';

export interface PublicSettingsData {
  serverDisplayName: string;
  panelIconUrl: string;
  homepageIconUrl: string;
  ticketForms: PublishedTicketForms;
  defaultLanguage: string;
  emailDelivery: boolean;
  signInMethod: SignInMethodId;
  theme: PublicTheme;
  customCssRevision: string;
  passkeyRpId: string;
  homepageEnabled: boolean;
  visitorStorageFull: boolean;
}

export function usePublicSettings() {
  return useQuery<PublicSettingsData>({
    queryKey: PUBLIC_SETTINGS_QUERY_KEY,
    queryFn: async () => {
      const settings = await protoFetch(PublicSettingsResponseSchema, PUBLIC_SETTINGS_PATH);
      return {
        serverDisplayName: settings.serverDisplayName,
        panelIconUrl: settings.panelIconUrl,
        homepageIconUrl: settings.homepageIconUrl,
        ticketForms: toPublishedTicketForms(settings.ticketFormSettings),
        defaultLanguage: settings.defaultLanguage,
        emailDelivery: settings.emailDelivery,
        signInMethod: toSignInMethod(settings.signInMethod),
        theme: toPublicTheme(settings.theme),
        customCssRevision: settings.customCssRevision,
        passkeyRpId: settings.passkeyRpId,
        homepageEnabled: settings.homepageEnabled,
        visitorStorageFull: settings.visitorStorageFull,
      };
    },
    staleTime: 1000 * 30,
    gcTime: 1000 * 60 * 10,
    refetchOnWindowFocus: true,
    ...RATE_LIMIT_AWARE_RETRY,
    ...GATES_ITS_OBSERVERS,
  });
}

export function useHomepageEnabled(): boolean {
  const { data } = usePublicSettings();
  return data?.homepageEnabled ?? true;
}

export function useSignInMethod(): SignInMethodId {
  const { data } = usePublicSettings();
  return data?.signInMethod ?? 'email-code';
}

export function useEmailDelivery(): boolean {
  const { data } = usePublicSettings();
  return data?.emailDelivery === true;
}

export function useVisitorStorageFull(): boolean {
  const { data } = usePublicSettings();
  return data?.visitorStorageFull === true;
}

export function usePasskeysAvailable(): boolean {
  const { data } = usePublicSettings();
  return canUsePasskeysAt(currentPageAddress(), data?.passkeyRpId ?? '');
}
