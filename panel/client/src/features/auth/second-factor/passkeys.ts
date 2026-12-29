export interface PageAddress {
  hostname: string;
  secureContext: boolean;
}

export function currentPageAddress(): PageAddress | null {
  return typeof window === 'undefined'
    ? null
    : { hostname: window.location.hostname, secureContext: window.isSecureContext };
}

export function canUsePasskeysAt(page: PageAddress | null, relyingPartyId: string): boolean {
  return page !== null && page.secureContext && relyingPartyId !== '' && page.hostname.toLowerCase() === relyingPartyId;
}
