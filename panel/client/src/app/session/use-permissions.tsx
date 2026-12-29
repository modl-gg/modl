import { useMemo, useCallback } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useAuth } from './use-auth';
import { PanelPermissionsResponseSchema } from '@proto/modl/v1/auth_pb.ts';
import { protoFetch } from '@/api/proto-fetch';
import { RATE_LIMIT_AWARE_RETRY } from '@/api/query-retry';
import { PERMISSIONS, SUPER_ADMIN_ROLE, canAttachTicketsAtCreation, canViewPlayers } from '@/app/session/permissions';
import { shouldLoadSettingsData, type SettingsAccess, type SettingsData } from '@/features/settings/settings-access';

export { PERMISSIONS };

const NO_PERMISSIONS: readonly string[] = [];

export function usePermissions() {
  const { user } = useAuth();

  const role = user?.role ?? '';
  const {
    data: serverPermissions,
    isPending: isPermissionsQueryPending,
    isError: isPermissionsQueryError,
    refetch: refetchPermissions,
  } = useQuery({
    queryKey: ['userPermissions', user?.role],
    queryFn: async () => {
      const response = await protoFetch(PanelPermissionsResponseSchema, '/v1/panel/auth/permissions');
      return response.permissions;
    },
    enabled: role.length > 0,
    staleTime: 5 * 60 * 1000,
    ...RATE_LIMIT_AWARE_RETRY,
  });

  const isPermissionsLoading = role.length > 0 && isPermissionsQueryPending;
  const isPermissionsError = role.length > 0 && isPermissionsQueryError && serverPermissions === undefined;
  const retryPermissions = useCallback(() => {
    void refetchPermissions();
  }, [refetchPermissions]);

  const userPermissions = serverPermissions ?? NO_PERMISSIONS;

  const grantedPermissions = useMemo(() => new Set(userPermissions), [userPermissions]);

  const isSuperAdmin = user?.role === SUPER_ADMIN_ROLE;

  const hasPermission = useCallback((permission: string): boolean => {
    if (!user) return false;
    return grantedPermissions.has(permission);
  }, [user, grantedPermissions]);

  const hasAllPermissions = useCallback((permissions: readonly string[]): boolean => {
    if (!user) return false;
    return permissions.every(permission => hasPermission(permission));
  }, [user, hasPermission]);

  const hasAnyPermission = useCallback((permissions: readonly string[]): boolean => {
    if (!user) return false;
    return permissions.some(permission => hasPermission(permission));
  }, [user, hasPermission]);

  const settingsAccess = useMemo<SettingsAccess>(
    () => ({ isSuperAdmin, hasPermission }),
    [isSuperAdmin, hasPermission]
  );

  const canLoadSettingsData = useCallback(
    (data: SettingsData): boolean => shouldLoadSettingsData(data, settingsAccess),
    [settingsAccess]
  );

  const canReadPunishmentTypes = useMemo(
    () => hasPermission(PERMISSIONS.ADMIN_SETTINGS_VIEW_PUNISHMENTS) || canViewPlayers(userPermissions),
    [hasPermission, userPermissions]
  );

  const canListStaff = hasPermission(PERMISSIONS.ADMIN_STAFF_MANAGE_MEMBERS);
  const canTagTickets = hasPermission(PERMISSIONS.TICKET_MANAGE_TAGS);
  const canHideTickets = hasPermission(PERMISSIONS.TICKET_MANAGE_HIDE);
  const canCloseTickets = hasPermission(PERMISSIONS.TICKET_CLOSE_ALL);
  const canAssignTickets = hasPermission(PERMISSIONS.TICKET_REPLY_ALL);
  const canAddPlayerNotes = hasPermission(PERMISSIONS.PLAYER_NOTE);
  const canModifyPunishments = hasPermission(PERMISSIONS.PUNISHMENT_MODIFY);
  const canAttachTicketsToNewPunishment = useMemo(
    () => user !== null && canAttachTicketsAtCreation(userPermissions),
    [user, userPermissions]
  );

  return {
    userPermissions,
    isPermissionsLoading,
    isPermissionsError,
    retryPermissions,
    isSuperAdmin,
    hasPermission,
    hasAllPermissions,
    hasAnyPermission,
    settingsAccess,
    canLoadSettingsData,
    canReadPunishmentTypes,
    canListStaff,
    canTagTickets,
    canHideTickets,
    canCloseTickets,
    canAssignTickets,
    canAddPlayerNotes,
    canModifyPunishments,
    canAttachTicketsToNewPunishment,
  };
}
