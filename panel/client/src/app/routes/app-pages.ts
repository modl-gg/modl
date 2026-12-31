type PageBranch = 'standalone' | 'public' | 'panel' | 'shared-replay';

interface AppPage {
  readonly branch: PageBranch;
  readonly titleKey: string;
  readonly listPage?: string;
  readonly reachableWithoutSettings?: true;
  readonly secondFactor?: true;
  readonly signIn?: true;
}

export const APP_PAGES = {
  '/panel': { branch: 'panel', titleKey: 'pageTitles.dashboard' },
  '/panel/lookup': { branch: 'panel', titleKey: 'pageTitles.playerLookup' },
  '/panel/player/:uuid': { branch: 'panel', titleKey: 'pageTitles.playerDetails', listPage: '/panel/lookup' },
  '/panel/tickets': { branch: 'panel', titleKey: 'pageTitles.tickets' },
  '/panel/tickets/:id': { branch: 'panel', titleKey: 'pageTitles.ticketDetails', listPage: '/panel/tickets' },
  '/panel/audit': { branch: 'panel', titleKey: 'pageTitles.audit' },
  '/panel/settings/:page?/:item?': { branch: 'panel', titleKey: 'pageTitles.settings' },
  '/auth': { branch: 'standalone', titleKey: 'pageTitles.login', signIn: true },
  '/panel/auth': { branch: 'standalone', titleKey: 'pageTitles.staffLogin', signIn: true },
  '/auth/link': { branch: 'standalone', titleKey: 'pageTitles.signIn', signIn: true, reachableWithoutSettings: true },
  '/setup/:step?': { branch: 'standalone', titleKey: 'pageTitles.setup', secondFactor: true, reachableWithoutSettings: true },
  '/appeal': { branch: 'standalone', titleKey: 'pageTitles.appeals' },
  '/submit-ticket/:type?': { branch: 'standalone', titleKey: 'pageTitles.submitTicket' },
  '/ticket/:id': { branch: 'standalone', titleKey: 'pageTitles.ticket' },
  '/accept-invitation': { branch: 'standalone', titleKey: 'pageTitles.acceptInvitation' },
  '/upload-evidence/:token': { branch: 'standalone', titleKey: 'pageTitles.uploadEvidence' },
  '/verify/:token': { branch: 'standalone', titleKey: 'pages.verify.title', secondFactor: true, reachableWithoutSettings: true },
  '/replay': { branch: 'standalone', titleKey: 'pageTitles.replay', reachableWithoutSettings: true },
  '/voice/:token': { branch: 'standalone', titleKey: 'voiceClip.title', reachableWithoutSettings: true },
  '/reset-password': { branch: 'standalone', titleKey: 'pageTitles.resetPassword', reachableWithoutSettings: true },
  '/replay/:token': { branch: 'shared-replay', titleKey: 'pageTitles.replay', reachableWithoutSettings: true },
  '/': { branch: 'public', titleKey: 'pageTitles.support' },
  '/knowledgebase': { branch: 'public', titleKey: 'pageTitles.knowledgebase' },
  '/article/:articleSlug': { branch: 'public', titleKey: 'pageTitles.knowledgebase', listPage: '/knowledgebase' },
  '/privacy/moderation': { branch: 'public', titleKey: 'privacy.title' },
} as const satisfies Readonly<Record<string, AppPage>>;

export type PagePath = keyof typeof APP_PAGES;

export type PagePathOf<B extends PageBranch> = {
  [P in PagePath]: (typeof APP_PAGES)[P]['branch'] extends B ? P : never;
}[PagePath];

const PANEL_PATH = '/panel';

const PAGES: readonly (readonly [string, AppPage])[] = Object.entries(APP_PAGES);

function segmentsOf(path: string): string[] {
  const inner = path.replace(/^\//, '').replace(/\/$/, '');
  return inner === '' ? [] : inner.split('/');
}

function matchesSegment(pattern: string, segment: string | undefined): boolean {
  if (segment === undefined) return pattern.startsWith(':') && pattern.endsWith('?');
  return pattern.startsWith(':') ? segment !== '' : segment === pattern;
}

function matchesPage(pattern: string, location: string): boolean {
  const patternSegments = segmentsOf(pattern);
  const segments = segmentsOf(location);
  return segments.length <= patternSegments.length
    && patternSegments.every((segment, index) => matchesSegment(segment, segments[index]));
}

function pageEntryOf(location: string): readonly [string, AppPage] | null {
  return PAGES.find(([pattern]) => matchesPage(pattern, location)) ?? null;
}

export function pageOf(location: string): AppPage | null {
  return pageEntryOf(location)?.[1] ?? null;
}

export interface PagePlace {
  readonly area: 'panel' | 'public';
  readonly level: 'home' | 'page' | 'record';
  readonly listPage: string | null;
}

function levelOf(pattern: string): PagePlace['level'] {
  if (pattern === '/') return 'home';
  return segmentsOf(pattern).some((segment) => segment.startsWith(':') && !segment.endsWith('?')) ? 'record' : 'page';
}

export function pagePlaceOf(location: string): PagePlace | null {
  const entry = pageEntryOf(location);
  if (entry === null) return null;
  const [pattern, page] = entry;
  if (page.signIn === true || page.secondFactor === true) return null;
  return { area: page.branch === 'panel' ? 'panel' : 'public', level: levelOf(pattern), listPage: page.listPage ?? null };
}

export function branchOf(location: string): PageBranch {
  return pageOf(location)?.branch ?? (location.startsWith(PANEL_PATH) ? 'panel' : 'public');
}

export function pageTitleKey(location: string): string | null {
  return pageOf(location)?.titleKey ?? null;
}

export function reachableWithoutSettings(location: string): boolean {
  return pageOf(location)?.reachableWithoutSettings === true;
}

export function needsSecondFactorGate(location: string): boolean {
  return pageOf(location)?.secondFactor === true || branchOf(location) === 'panel';
}

export function needsSignedInProfile(location: string): boolean {
  return pageOf(location)?.signIn === true || needsSecondFactorGate(location);
}
