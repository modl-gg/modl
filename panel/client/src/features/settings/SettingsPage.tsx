import { Suspense } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Redirect, useParams } from 'wouter';
import { ChevronLeft } from 'lucide-react';
import { FadingScroll } from '@/components/ui/FadingScroll';
import PageContainer from '@/components/ui/PageContainer';
import { SETTINGS_ITEM_VIEWS, SETTINGS_PAGE_VIEWS } from '@/features/settings/settings-pages';
import { SettingsLoading } from '@/features/settings/layout/SettingsSections';
import { PageSlide } from '@/app/shell/PageSlide';
import { LargeText } from '@/components/ui/text-size';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { SettingsPageFrame } from '@/features/settings/layout/SettingsPageFrame';
import { SettingsSaveScope } from '@/features/settings/save/SettingsSaveScope';
import { useViewportNarrowerThan } from '@/lib/browser/use-viewport-narrower-than';
import { usePermissions } from '@/app/session/use-permissions';
import {
  SETTINGS_ROOT_PATH,
  accessibleSettingsGroups,
  canModifySettingsPage,
  resolveSettingsPage,
  settingsPagePath,
  type AccessibleSettingsGroup,
  type SettingsGroupId,
  type SettingsPageId,
} from '@/features/settings/settings-access';
import { movesUnder, type PageMoveRule } from '@/lib/navigation/page-moves';
import { cn } from '@/lib/utils';
import { SETTINGS_PAGE_HELP } from '@/features/settings/wiki-help';

const SIDE_MENU_MIN_VIEWPORT_WIDTH = 1024;

const PAGE_VIEW_CLASSES = 'flex min-h-[calc(100dvh-8rem)] min-w-0 flex-1 flex-col';
const PAGE_SLIDE_CLASSES = 'flex min-w-0 flex-1 flex-col';
const menuMoves = movesUnder(SETTINGS_ROOT_PATH);

const GROUP_TITLE_KEYS: Record<SettingsGroupId, string> = {
  account: 'settings.groups.account',
  general: 'settings.groups.general',
  staff: 'settings.groups.staff',
  moderation: 'settings.groups.moderation',
  tickets: 'settings.groups.tickets',
  'public-site': 'settings.groups.publicSite',
  system: 'settings.groups.system',
};

const PAGE_TITLE_KEYS: Record<SettingsPageId, string> = {
  profile: 'settings.pages.profile',
  security: 'settings.pages.security',
  panel: 'settings.pages.panel',
  'minecraft-servers': 'settings.pages.minecraftServers',
  email: 'settings.pages.email',
  webhooks: 'settings.pages.webhooks',
  members: 'settings.pages.members',
  roles: 'settings.pages.roles',
  'sign-in': 'settings.pages.signIn',
  'punishment-types': 'settings.pages.punishmentTypes',
  'player-addresses': 'settings.pages.playerAddresses',
  replays: 'settings.pages.replays',
  transcription: 'settings.pages.transcription',
  'voice-chat': 'settings.pages.voiceChat',
  'live-moderation': 'settings.pages.liveModeration',
  forms: 'settings.pages.forms',
  appeals: 'settings.pages.appeals',
  labels: 'settings.pages.labels',
  'quick-replies': 'settings.pages.quickReplies',
  'ai-moderation': 'settings.pages.aiModeration',
  homepage: 'settings.pages.homepage',
  knowledgebase: 'settings.pages.knowledgebase',
  theme: 'settings.pages.theme',
  storage: 'settings.pages.storage',
  updates: 'settings.pages.updates',
  status: 'settings.pages.status',
};

interface SettingsNavProps {
  groups: AccessibleSettingsGroup[];
  activePage: SettingsPageId | null;
  touch: boolean;
}

function SettingsNav({ groups, activePage, touch }: SettingsNavProps) {
  const { t } = useTranslation();

  return (
    <nav aria-label={t('settings.page.title')} className={touch ? 'space-y-5' : 'space-y-2.5'}>
      {groups.map((group) => (
        <div key={group.id} className="space-y-0.5">
          <h3 className="px-3 text-sm font-semibold text-foreground">{t(GROUP_TITLE_KEYS[group.id])}</h3>
          <ul>
            {group.pages.map((pageId) => {
              const active = pageId === activePage;
              return (
                <li key={pageId}>
                  <Link
                    href={settingsPagePath(pageId)}
                    aria-current={active ? 'page' : undefined}
                    className={cn(
                      'flex items-center rounded-md pl-6 pr-3 text-sm transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring',
                      touch ? 'h-11' : 'h-6.5',
                      active ? 'bg-muted font-medium text-foreground' : 'text-muted-foreground hover:bg-muted/50 hover:text-foreground',
                    )}
                  >
                    {t(PAGE_TITLE_KEYS[pageId])}
                  </Link>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </nav>
  );
}

interface SettingsPageViewProps {
  pageId: SettingsPageId;
  item: string | undefined;
  moves: PageMoveRule;
  canModify: boolean;
}

function SettingsPageView({ pageId, item, moves, canModify }: SettingsPageViewProps) {
  const { t } = useTranslation();
  const PageContent = SETTINGS_PAGE_VIEWS[pageId];

  if (item !== undefined) {
    const ItemContent = SETTINGS_ITEM_VIEWS[pageId];
    if (ItemContent === undefined) return <Redirect to={settingsPagePath(pageId)} replace />;
    return (
      <LargeText className={PAGE_VIEW_CLASSES}>
        <Suspense fallback={<SettingsLoading />}>
          <PageSlide rule={moves} className={PAGE_SLIDE_CLASSES}>
            <ItemContent key={item} item={item} canModify={canModify} />
          </PageSlide>
        </Suspense>
      </LargeText>
    );
  }

  return (
    <LargeText className={PAGE_VIEW_CLASSES}>
      <PageSlide rule={moves} className={PAGE_SLIDE_CLASSES}>
        <SettingsPageFrame key={pageId} title={t(PAGE_TITLE_KEYS[pageId])} help={SETTINGS_PAGE_HELP[pageId]} canModify={canModify}>
          <SettingsSaveScope>
            <Suspense fallback={<SettingsLoading />}>
              <PageContent />
            </Suspense>
          </SettingsSaveScope>
        </SettingsPageFrame>
      </PageSlide>
    </LargeText>
  );
}

function BackToSettings() {
  const { t } = useTranslation();
  return (
    <Link href={SETTINGS_ROOT_PATH} className="mb-4 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
      <ChevronLeft className="h-4 w-4" aria-hidden="true" />
      {t('settings.page.title')}
    </Link>
  );
}

const Settings = () => {
  const { t } = useTranslation();
  const { page, item } = useParams<{ page?: string; item?: string }>();
  const stacked = useViewportNarrowerThan(SIDE_MENU_MIN_VIEWPORT_WIDTH);
  const { settingsAccess, isPermissionsLoading, isPermissionsError, retryPermissions } = usePermissions();

  if (isPermissionsError) return <PageContainer><LoadFailure message={t('common.unknownError')} onRetry={retryPermissions} /></PageContainer>;
  if (isPermissionsLoading) return <SettingsLoading />;

  const resolution = resolveSettingsPage({ page, menuAtRoot: stacked }, settingsAccess);
  if (resolution.kind === 'redirect') return <Redirect to={settingsPagePath(resolution.pageId)} replace />;

  const groups = accessibleSettingsGroups(settingsAccess);
  const activePage = resolution.kind === 'page' ? resolution.pageId : null;

  return (
    <PageContainer>
      <div className={stacked ? 'flex items-start' : 'grid grid-cols-[13rem_minmax(0,1fr)] items-start gap-8 xl:grid-cols-[minmax(13rem,1fr)_minmax(0,58rem)_minmax(0,1fr)] xl:gap-10 xl:pr-24'}>
        {!stacked && (
          <aside className="sticky top-14 -mb-14 w-52 shrink-0 justify-self-end">
            <FadingScroll className="-mx-1 max-h-[calc(100dvh-3.5rem)] px-1">
              <div className="pb-6">
                <SettingsNav groups={groups} activePage={activePage} touch={false} />
              </div>
            </FadingScroll>
          </aside>
        )}
        {activePage === null && (
          <PageSlide rule={menuMoves} className="min-w-0 flex-1">
            <h2 className="mb-6 text-xl font-semibold">{t('settings.page.title')}</h2>
            <SettingsNav groups={groups} activePage={null} touch />
          </PageSlide>
        )}
        {activePage !== null && (
          <div className="flex min-w-0 flex-1 flex-col">
            {stacked && <BackToSettings />}
            <SettingsPageView
              pageId={activePage}
              item={item}
              moves={stacked ? menuMoves : movesUnder(settingsPagePath(activePage))}
              canModify={canModifySettingsPage(activePage, settingsAccess)}
            />
          </div>
        )}
      </div>
    </PageContainer>
  );
};

export default Settings;
