import { lazy, type ComponentType } from 'react';
import type { SettingsPageId } from '@/features/settings/settings-access';

const CustomCssSettings = lazy(async () => import('./public-site/CustomCssSettings'));
const DatabaseSettings = lazy(async () => import('./system/DatabaseSettings'));
const DataRetentionSettings = lazy(async () => import('./system/DataRetentionSettings'));
const HomepageSettingsPage = lazy(async () => import('./public-site/HomepageSettingsPage'));
const LiveModerationSettings = lazy(async () => import('./moderation/live-moderation/LiveModerationSettings'));
const KnowledgebaseSettings = lazy(async () => import('./public-site/KnowledgebaseSettings'));
const MailSettingsCard = lazy(async () => import('./general/email/MailSettingsCard'));
const MinecraftServersSettings = lazy(async () => import('./general/minecraft-servers/MinecraftServersSettings'));
const PanelSettings = lazy(async () => import('./general/panel/PanelSettings'));
const PlayerAddressSettings = lazy(async () => import('./moderation/player-addresses/PlayerAddressSettings'));
const PublicThemeSettings = lazy(async () => import('./public-site/PublicThemeSettings'));
const ProfileSettings = lazy(async () => import('./account/ProfileSettings'));
const EscalationSettings = lazy(async () => import('./moderation/punishment-types/EscalationSettings'));
const PunishmentTypeEditor = lazy(async () => import('./moderation/punishment-types/PunishmentTypeEditor'));
const PunishmentTypesSettings = lazy(async () => import('./moderation/punishment-types/PunishmentTypesSettings'));
const RoleEditor = lazy(async () => import('./staff/roles/RoleEditor'));
const RolesSettings = lazy(async () => import('./staff/roles/RolesSettings'));
const SecuritySettings = lazy(async () => import('./account/SecuritySettings'));
const SignInSettingsCard = lazy(async () => import('./staff/sign-in/SignInSettingsCard').then((module) => ({ default: module.SignInSettingsCard })));
const StaffManagementPanel = lazy(async () => import('./staff/members/StaffManagementPanel'));
const StatusSettings = lazy(async () => import('./system/StatusSettings'));
const StorageSettings = lazy(async () => import('./system/storage/StorageSettings'));
const TicketAiModerationSettings = lazy(async () => import('./tickets/ai-moderation/TicketAiModerationSettings'));
const TranscriptionSettings = lazy(async () => import('./moderation/transcription/TranscriptionSettings'));
const ReplaySettings = lazy(async () => import('./moderation/replays/ReplaySettings'));
const QuickRepliesSettings = lazy(async () => import('./tickets/TicketSettings').then((module) => ({ default: module.QuickRepliesSettings })));
const TicketFormsSettings = lazy(async () => import('./tickets/TicketSettings').then((module) => ({ default: module.TicketFormsSettings })));
const TicketLabelsSettings = lazy(async () => import('./tickets/TicketSettings').then((module) => ({ default: module.TicketLabelsSettings })));
const UpdatesSettings = lazy(async () => import('./system/UpdatesSettings'));
const VoiceChatSettings = lazy(async () => import('./moderation/voice-chat/VoiceChatSettings'));
const WebhookSettings = lazy(async () => import('./general/webhooks/WebhookSettings'));

export const SETTINGS_PAGE_VIEWS: Record<SettingsPageId, ComponentType> = {
  profile: ProfileSettings,
  security: SecuritySettings,
  panel: PanelSettings,
  'minecraft-servers': MinecraftServersSettings,
  email: MailSettingsCard,
  webhooks: WebhookSettings,
  members: StaffManagementPanel,
  roles: RolesSettings,
  'sign-in': SignInSettingsCard,
  'punishment-types': PunishmentTypesSettings,
  escalation: EscalationSettings,
  'player-addresses': PlayerAddressSettings,
  replays: ReplaySettings,
  transcription: TranscriptionSettings,
  'voice-chat': VoiceChatSettings,
  'live-moderation': LiveModerationSettings,
  forms: TicketFormsSettings,
  labels: TicketLabelsSettings,
  'quick-replies': QuickRepliesSettings,
  'ai-moderation': TicketAiModerationSettings,
  homepage: HomepageSettingsPage,
  knowledgebase: KnowledgebaseSettings,
  theme: PublicThemeSettings,
  'custom-css': CustomCssSettings,
  storage: StorageSettings,
  database: DatabaseSettings,
  'data-retention': DataRetentionSettings,
  updates: UpdatesSettings,
  status: StatusSettings,
};

export interface SettingsItemProps {
  readonly item: string;
  readonly canModify: boolean;
}

export const SETTINGS_ITEM_VIEWS: Partial<Record<SettingsPageId, ComponentType<SettingsItemProps>>> = {
  'punishment-types': PunishmentTypeEditor,
  roles: RoleEditor,
};
