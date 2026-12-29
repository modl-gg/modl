import { PanelResource, PanelResourceSchema, Topic } from '@proto/modl/v1/realtime_pb.ts';

import {
  AUDIT_TARGETS,
  HOMEPAGE_TARGETS,
  KNOWLEDGEBASE_TARGETS,
  NOTIFICATION_TARGETS,
  playerInvalidationTargets,
  punishmentInvalidationTargets,
  SETTINGS_TARGETS,
  TICKET_TARGETS,
  type InvalidationTarget,
} from './realtime-invalidation-targets.ts';
import { SIGNED_IN_PROFILE_QUERY_KEY } from '@/app/session/session-cache.ts';

type TargetsOf = (resourceId?: string) => readonly InvalidationTarget[];

export const PANEL_TOPICS: readonly Topic[] = [
  Topic.PANEL_TICKETS,
  Topic.PANEL_PLAYERS,
  Topic.PANEL_PUNISHMENTS,
  Topic.PANEL_STAFF,
  Topic.PANEL_ROLES,
  Topic.PANEL_SETTINGS,
  Topic.PANEL_PUNISHMENT_TYPES,
  Topic.PANEL_KNOWLEDGEBASE,
  Topic.PANEL_AUDIT,
  Topic.PANEL_HOMEPAGE,
  Topic.PANEL_APPEALS,
  Topic.PANEL_NOTIFICATIONS,
];

const STAFF_TARGETS: readonly InvalidationTarget[] = [
  SIGNED_IN_PROFILE_QUERY_KEY,
  ['/v1/panel/staff'],
  ['/v1/panel/roles'],
  ['/v1/panel/roles/permissions'],
  ['userPermissions'],
];

const RESOURCE_TARGETS: Readonly<Record<PanelResource, TargetsOf>> = {
  [PanelResource.UNSPECIFIED]: () => [],
  [PanelResource.PLAYERS]: playerInvalidationTargets,
  [PanelResource.PUNISHMENTS]: (punishmentId) => punishmentInvalidationTargets(punishmentId),
  [PanelResource.STAFF]: () => STAFF_TARGETS,
  [PanelResource.ROLES]: () => STAFF_TARGETS,
  [PanelResource.SETTINGS]: () => SETTINGS_TARGETS,
  [PanelResource.PUNISHMENT_TYPES]: () => SETTINGS_TARGETS,
  [PanelResource.KNOWLEDGEBASE]: () => KNOWLEDGEBASE_TARGETS,
  [PanelResource.AUDIT]: () => AUDIT_TARGETS,
  [PanelResource.HOMEPAGE]: () => HOMEPAGE_TARGETS,
  [PanelResource.APPEALS]: () => TICKET_TARGETS,
  [PanelResource.TICKETS]: () => TICKET_TARGETS,
  [PanelResource.NOTIFICATIONS]: () => NOTIFICATION_TARGETS,
};

function knownPanelResource(resource: PanelResource): PanelResource {
  return resource in PanelResourceSchema.value ? resource : PanelResource.UNSPECIFIED;
}

export function panelResourceTargets(resource: PanelResource, resourceId?: string): readonly InvalidationTarget[] {
  return RESOURCE_TARGETS[knownPanelResource(resource)](resourceId?.trim());
}
