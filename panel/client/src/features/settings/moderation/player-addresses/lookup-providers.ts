import type { IpLookupProviderId, KeyedIpLookupProviderId } from '@/features/settings/moderation/player-addresses/player-addresses';

export const LOOKUP_PROVIDER_NAMES: Record<IpLookupProviderId, string> = {
  proxycheck: 'proxycheck.io',
  vpnapi: 'vpnapi.io',
  iphub: 'IPHub',
  ipapi_is: 'ipapi.is',
  vpndetection: 'VPNDetection',
  proxycheck_nokey: 'proxycheck.io',
};

export const LOOKUP_PROVIDER_SIGN_UP: Record<KeyedIpLookupProviderId, string> = {
  proxycheck: 'https://proxycheck.io/dashboard/',
  vpnapi: 'https://vpnapi.io/signup',
  iphub: 'https://iphub.info/register',
  ipapi_is: 'https://ipapi.is/app/signup',
  vpndetection:
    'https://app.vpndetection.io/auth/signup?utm_source=github&utm_medium=referral&utm_campaign=integration-modl',
};
