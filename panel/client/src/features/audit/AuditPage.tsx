import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { StatusBanner } from '@/components/ui/StatusBanner';
import { ReportTabs } from '@/features/audit/ReportTabs';
import { ReportQueryGate, type ReportQuery } from '@/features/audit/ReportQueryGate';
import PageContainer from '@/components/ui/PageContainer';
import { PermissionWrapper } from '@/features/audit/PermissionWrapper';
import { AuditLogSection } from '@/features/audit/AuditLogSection';
import { AuditPeriodSelect } from '@/features/audit/AuditPeriodSelect';
import { AuditOverviewSection, type AuditOverviewSectionProps } from '@/features/audit/AuditOverviewSection';
import { AuditTicketsSection } from '@/features/audit/AuditTicketsSection';
import { AuditPunishmentsSection } from '@/features/audit/AuditPunishmentsSection';
import { AuditStaffSection } from '@/features/audit/AuditStaffSection';
import { AuditPlayersSection } from '@/features/audit/AuditPlayersSection';
import {
  useAuditLog,
  usePlayerActivity,
  usePunishmentAnalytics,
  useStaffPerformance,
  useTicketAnalytics,
  type StaffPerformance,
} from '@/features/audit/audit';
import { AUDIT_QUERY_ROOTS } from '@/features/audit/audit-query-keys';
import { usePermissions } from '@/app/session/use-permissions';
import { AUDIT_PAGE_PERMISSIONS, auditAccess, auditTabs, shownAuditTab, type AuditAccess, type AuditTab } from '@/features/audit/audit-access';
import { cn } from '@/lib/utils';

const AUDIT_TAB_LABEL_KEYS = {
  overview: 'audit.tabOverview',
  tickets: 'audit.tabTickets',
  punishments: 'audit.tabPunishments',
  staff: 'audit.tabStaff',
  players: 'audit.tabPlayers',
  log: 'audit.tabLog',
} as const satisfies Record<AuditTab, string>;

const DEFAULT_PERIOD = '30d';
const NO_STAFF: readonly StaffPerformance[] = [];

type AuditReportName = 'staffPerformance' | 'punishmentAnalytics' | 'playerActivity' | 'ticketAnalytics' | 'auditLog';

function reportsOf(tab: AuditTab, access: AuditAccess): readonly AuditReportName[] {
  switch (tab) {
    case 'overview':
      return ['ticketAnalytics', 'punishmentAnalytics', 'playerActivity'];
    case 'tickets':
      return ['ticketAnalytics'];
    case 'punishments':
      return access.analytics ? ['punishmentAnalytics'] : [];
    case 'staff':
      return ['staffPerformance'];
    case 'players':
      return ['playerActivity'];
    case 'log':
      return ['auditLog'];
  }
}

function AuditReport({ access }: { access: AuditAccess }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [selectedTab, setSelectedTab] = useState<AuditTab>('overview');
  const [period, setPeriod] = useState(DEFAULT_PERIOD);
  const tab = shownAuditTab(selectedTab, access);

  const shownReports = reportsOf(tab, access);

  const staffPerformance = useStaffPerformance(period, { enabled: shownReports.includes('staffPerformance') });
  const punishmentAnalytics = usePunishmentAnalytics(period, { enabled: shownReports.includes('punishmentAnalytics') });
  const playerActivity = usePlayerActivity(period, { enabled: shownReports.includes('playerActivity') });
  const ticketAnalytics = useTicketAnalytics(period, { enabled: shownReports.includes('ticketAnalytics') });
  const auditLog = useAuditLog({ enabled: shownReports.includes('auditLog') });

  const reports = { staffPerformance, punishmentAnalytics, playerActivity, ticketAnalytics, auditLog } satisfies Record<AuditReportName, ReportQuery>;
  const queries = shownReports.map((name) => reports[name]);
  const isRefreshing = queries.some((query) => query.isRefetching);
  const refresh = () => {
    for (const queryKey of AUDIT_QUERY_ROOTS) void queryClient.refetchQueries({ queryKey, type: 'active' });
  };

  return (
    <PageContainer>
      <div className="flex flex-col space-y-8">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <h2 className="text-xl font-semibold">{t('audit.title')}</h2>
          <div className="flex items-center gap-2">
            {tab !== 'log' && <AuditPeriodSelect value={period} onChange={setPeriod} />}
            <Button
              variant="ghost"
              size="icon"
              className="text-muted-foreground"
              onClick={refresh}
              disabled={isRefreshing}
              aria-label={t('audit.refresh')}
            >
              <RefreshCw className={cn('h-5 w-5', isRefreshing && 'animate-spin')} />
            </Button>
          </div>
        </div>

        <ReportTabs
          label={t('audit.title')}
          value={tab}
          onChange={setSelectedTab}
          tabs={auditTabs(access).map((value) => ({ value, label: t(AUDIT_TAB_LABEL_KEYS[value]) }))}
        >
          <ReportQueryGate queries={queries}>
            <AuditTabContent
              tab={tab}
              access={access}
              period={period}
              staff={staffPerformance.data ?? NO_STAFF}
              log={auditLog}
              sections={{
                ticketAnalytics: ticketAnalytics.data,
                punishmentAnalytics: punishmentAnalytics.data,
                playerActivity: playerActivity.data,
              }}
            />
          </ReportQueryGate>
        </ReportTabs>
      </div>
    </PageContainer>
  );
}

function AuditTabContent({ tab, access, period, staff, log, sections }: {
  tab: AuditTab;
  access: AuditAccess;
  period: string;
  staff: readonly StaffPerformance[];
  log: ReturnType<typeof useAuditLog>;
  sections: AuditOverviewSectionProps;
}) {
  switch (tab) {
    case 'overview':
      return <AuditOverviewSection {...sections} />;
    case 'tickets':
      return <AuditTicketsSection analytics={sections.ticketAnalytics} />;
    case 'punishments':
      return (
        <AuditPunishmentsSection
          analytics={sections.punishmentAnalytics}
          showCharts={access.analytics}
          showList={access.logs}
        />
      );
    case 'staff':
      return <AuditStaffSection staff={staff} period={period} />;
    case 'players':
      return <AuditPlayersSection activity={sections.playerActivity} />;
    case 'log':
      return <AuditLogSection log={log} />;
  }
}

export default function AuditPage() {
  const { t } = useTranslation();
  const { userPermissions } = usePermissions();
  return (
    <PermissionWrapper
      permissions={AUDIT_PAGE_PERMISSIONS}
      match="any"
      fallback={(
        <PageContainer title={t('audit.title')}>
          <StatusBanner variant="error">{t('audit.noPermission')}</StatusBanner>
        </PageContainer>
      )}
    >
      <AuditReport access={auditAccess(userPermissions)} />
    </PermissionWrapper>
  );
}
