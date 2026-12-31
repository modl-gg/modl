import { useTranslation } from 'react-i18next';
import type { EmbedTemplateType } from './webhook-draft';

export const TEMPLATE_VARIABLES: Record<EmbedTemplateType, readonly string[]> = {
  newTickets: ['id', 'type', 'title', 'priority', 'category', 'submittedBy', 'ticketUrl', 'panelUrl'],
  newPunishments: ['id', 'playerName', 'playerUuid', 'type', 'severity', 'reason', 'duration', 'issuer', 'ticketId', 'playerUrl', 'panelUrl'],
  auditLogs: ['user', 'action', 'target', 'details', 'auditUrl', 'panelUrl'],
};

const SAMPLE_PANEL_URL = 'https://panel.example.com';
const SAMPLE_PLAYER_NAME = 'Griefer123';
const SAMPLE_PLAYER_UUID = '069a79f4-44e9-4726-a5be-fca90e38aaf5';

export function useTemplateExamples(templateType: EmbedTemplateType): Readonly<Record<string, string>> {
  const { t } = useTranslation();
  const ticketType = t('settings.webhook.sample.ticketType');
  const punishmentType = t('settings.webhook.sample.punishmentType');
  switch (templateType) {
    case 'newTickets':
      return {
        id: 'SUPPORT-123456',
        type: ticketType,
        title: t('settings.webhook.sample.ticketTitle'),
        priority: 'HIGH',
        category: ticketType,
        submittedBy: 'PlayerName',
        ticketUrl: `${SAMPLE_PANEL_URL}/panel/tickets/SUPPORT-123456`,
        panelUrl: SAMPLE_PANEL_URL,
      };
    case 'newPunishments':
      return {
        id: 'PUN-789012',
        playerName: SAMPLE_PLAYER_NAME,
        type: punishmentType,
        severity: 'regular',
        reason: t('settings.webhook.sample.punishmentReason'),
        duration: '7d',
        issuer: 'ModeratorName',
        ticketId: 'REPORT-456789',
        playerUuid: SAMPLE_PLAYER_UUID,
        playerUrl: `${SAMPLE_PANEL_URL}/panel/player/${SAMPLE_PLAYER_UUID}`,
        panelUrl: SAMPLE_PANEL_URL,
      };
    case 'auditLogs':
      return {
        user: 'AdminName',
        action: t('settings.webhook.sample.auditAction', { type: punishmentType, player: SAMPLE_PLAYER_NAME }),
        target: SAMPLE_PLAYER_NAME,
        details: punishmentType,
        auditUrl: `${SAMPLE_PANEL_URL}/panel/audit`,
        panelUrl: SAMPLE_PANEL_URL,
      };
  }
}
