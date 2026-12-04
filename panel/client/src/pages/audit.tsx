import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { StatusBanner } from '@/components/ui/status-banner';
import { ReportTabs } from '@/components/report/ReportTabs';
import { ReportQueryGate, type ReportQuery } from '@/components/report/ReportQueryGate';
import PageContainer from '@/components/layout/PageContainer';
import { PermissionWrapper } from '@/components/PermissionWrapper';
import { AuditPeriodSelect } from '@/components/audit/AuditPeriodSelect';
import { AuditOverviewSection, type AuditOverviewSectionProps } from '@/components/audit/AuditOverviewSection';
import { AuditTicketsSection } from '@/components/audit/AuditTicketsSection';
import { AuditPunishmentsSection } from '@/components/audit/AuditPunishmentsSection';
import { AuditStaffSection } from '@/components/audit/AuditStaffSection';
import { AuditPlayersSection } from '@/components/audit/AuditPlayersSection';
import { usePlayerActivity, usePunishmentAnalytics, useStaffPerformance, useTicketAnalytics, type StaffPerformance } from '@/hooks/data/audit';
import { usePermissions } from '@/hooks/use-permissions';
import { AUDIT_PAGE_PERMISSIONS, auditAccess, auditTabs, shownAuditTab, type AuditAccess, type AuditTab } from '@/lib/audit-access';
import { cn } from '@/lib/utils';

const AUDIT_TAB_LABEL_KEYS = {
  overview: 'audit.tabOverview',
  tickets: 'audit.tabTickets',
  punishments: 'audit.tabPunishments',
  staff: 'audit.tabStaff',
  players: 'audit.tabPlayers',
} as const satisfies Record<AuditTab, string>;

const DEFAULT_PERIOD = '30d';
const NO_STAFF: readonly StaffPerformance[] = [];

function AuditReport({ access }: { access: AuditAccess }) {
  const { t } = useTranslation();
  const [selectedTab, setSelectedTab] = useState<AuditTab>('overview');
  const [period, setPeriod] = useState(DEFAULT_PERIOD);
  const tab = shownAuditTab(selectedTab, access);

  const staffPerformance = useStaffPerformance(period, { enabled: access.logs });
  const punishmentAnalytics = usePunishmentAnalytics(period, { enabled: access.analytics });
  const playerActivity = usePlayerActivity(period, { enabled: access.analytics });
  const ticketAnalytics = useTicketAnalytics(period, { enabled: access.analytics });

  const queries = [
    ...(access.logs ? [staffPerformance] : []),
    ...(access.analytics ? [punishmentAnalytics, playerActivity, ticketAnalytics] : []),
  ];
  const isRefreshing = queries.some((query) => query.isRefetching);
  const refresh = () => {
    for (const query of queries) void query.refetch();
  };

  return (
    <PageContainer>
      <div className="flex flex-col space-y-8">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <h2 className="text-xl font-semibold">{t('audit.title')}</h2>
          <div className="flex items-center gap-2">
            <AuditPeriodSelect value={period} onChange={setPeriod} />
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
          <ReportQueryGate queries={tabQueries(tab, access, { staffPerformance, punishmentAnalytics, playerActivity, ticketAnalytics })}>
            <AuditTabContent
              tab={tab}
              access={access}
              period={period}
              staff={staffPerformance.data ?? NO_STAFF}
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

interface AuditQueries {
  staffPerformance: ReportQuery;
  punishmentAnalytics: ReportQuery;
  playerActivity: ReportQuery;
  ticketAnalytics: ReportQuery;
}

function tabQueries(tab: AuditTab, access: AuditAccess, queries: AuditQueries): readonly ReportQuery[] {
  switch (tab) {
    case 'overview':
      return [queries.ticketAnalytics, queries.punishmentAnalytics, queries.playerActivity];
    case 'tickets':
      return [queries.ticketAnalytics];
    case 'punishments':
      return access.analytics ? [queries.punishmentAnalytics] : [];
    case 'staff':
      return [queries.staffPerformance];
    case 'players':
      return [queries.playerActivity];
  }
}

function AuditTabContent({ tab, access, period, staff, sections }: {
  tab: AuditTab;
  access: AuditAccess;
  period: string;
  staff: readonly StaffPerformance[];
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
          staffNames={staff.map((member) => member.username)}
        />
      );
    case 'staff':
      return <AuditStaffSection staff={staff} period={period} />;
    case 'players':
      return <AuditPlayersSection activity={sections.playerActivity} />;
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
