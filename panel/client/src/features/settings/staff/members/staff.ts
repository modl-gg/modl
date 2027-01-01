import { useQuery, useMutation, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import { PanelAuthResponseSchema } from '@proto/modl/v1/auth_pb.ts';
import {
  AcceptInvitationRequestSchema,
  InviteResultResponseSchema,
  InviteStaffRequestSchema,
  type InviteResultResponse,
  type RoleMutationResponse,
  type RoleResponse,
  PanelStaffListResponseSchema,
  PanelRoleListResponseSchema,
  PermissionsResponseSchema,
  RoleRequestSchema,
  RoleMutationResponseSchema,
  AssignMinecraftPlayerRequestSchema,
  StaffMemberAction as ProtoStaffMemberAction,
  StaffMemberKind as ProtoStaffMemberKind,
  StaffMutationResponseSchema,
  UpdateStaffRoleRequestSchema,
  RenameStaffRequestSchema,
  ReorderRolesRequestSchema,
} from '@proto/modl/v1/staff_panel_pb.ts';
import { ApiHttpError } from '@/api/http-error';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { isoToMillis, millisToIso, toNum } from '@/api/proto-ui';
import { optionalField } from '@/lib/defined-fields';
import { invalidateSignedInProfile } from '@/app/session/session-cache';
import type { QueryGate } from '@/api/query-gate';
import { invalidateQueryKeys, useInvalidatingMutation } from '@/api/invalidating-mutation';
import { isSignedInEmail } from '@/app/session/signed-in-profile';
import { ASSIGNABLE_STAFF_QUERY_KEY, PANEL_TICKETS_QUERY_ROOT } from '@/features/ticket/ticket-query-keys';

export type StaffAction =
  | 'rename'
  | 'change-role'
  | 'remove'
  | 'assign-minecraft-player'
  | 'resend-invitation'
  | 'cancel-invitation';

export interface GrantableRole {
  readonly id: string;
  readonly name: string;
}

export interface StaffListing {
  readonly staff: readonly StaffMember[];
  readonly grantableRoles: readonly GrantableRole[];
}

export interface StaffMember {
  id: string;
  email: string;
  username: string;
  role: string;
  kind: StaffMemberKind;
  createdAt: string;
  assignedMinecraftUuid?: string;
  assignedMinecraftUsername?: string;
  allowedActions: ReadonlySet<StaffAction>;
}

export type StaffMemberKind = 'active' | 'invitation';

function staffMemberKindOf(kind: ProtoStaffMemberKind): StaffMemberKind {
  switch (kind) {
    case ProtoStaffMemberKind.INVITATION:
      return 'invitation';
    case ProtoStaffMemberKind.ACTIVE:
    case ProtoStaffMemberKind.UNSPECIFIED:
      return 'active';
  }
}

const STAFF_ACTIONS: ReadonlyMap<ProtoStaffMemberAction, StaffAction> = new Map<ProtoStaffMemberAction, StaffAction>([
  [ProtoStaffMemberAction.RENAME, 'rename'],
  [ProtoStaffMemberAction.CHANGE_ROLE, 'change-role'],
  [ProtoStaffMemberAction.REMOVE, 'remove'],
  [ProtoStaffMemberAction.ASSIGN_MINECRAFT_PLAYER, 'assign-minecraft-player'],
  [ProtoStaffMemberAction.RESEND_INVITATION, 'resend-invitation'],
  [ProtoStaffMemberAction.CANCEL_INVITATION, 'cancel-invitation'],
]);

function staffActionsOf(actions: readonly ProtoStaffMemberAction[]): ReadonlySet<StaffAction> {
  return new Set(actions.flatMap((action) => STAFF_ACTIONS.get(action) ?? []));
}

export function isPendingInvitation(member: StaffMember): boolean {
  return member.kind === 'invitation';
}

export interface StaffRole {
  id: string;
  name: string;
  description: string;
  permissions: string[];
  isDefault: boolean;
  order: number;
  userCount: number;
  updatedAt: string;
}

export interface RolesResult {
  roles: StaffRole[];
}

export const STAFF_PERMISSION_CATEGORIES = ['punishment', 'player', 'ticket', 'admin', 'staff', 'voice'] as const;

export type StaffPermissionCategory = (typeof STAFF_PERMISSION_CATEGORIES)[number];

function isStaffPermissionCategory(category: string): category is StaffPermissionCategory {
  return STAFF_PERMISSION_CATEGORIES.some((known) => known === category);
}

export interface StaffPermission {
  id: string;
  name: string;
  description: string;
  category: StaffPermissionCategory;
  parentId: string | null;
}

export interface PermissionsResult {
  permissions: StaffPermission[];
  categories: Record<string, string>;
}

export const STAFF_QUERY_KEY = ['/v1/panel/staff'] as const;
const ROLES_PATH = '/v1/panel/roles';
const ROLES_QUERY_KEY = [ROLES_PATH] as const;
const ROLE_DEPENDENT_QUERY_KEYS = [ROLES_QUERY_KEY, STAFF_QUERY_KEY] as const;
const STAFF_NAME_QUERY_KEYS = [STAFF_QUERY_KEY, ASSIGNABLE_STAFF_QUERY_KEY, PANEL_TICKETS_QUERY_ROOT] as const;
export const ROLE_CHANGED_CODE = 'ROLE_CHANGED';

export interface InviteLink {
  email: string;
  url: string;
}

export interface InviteStaffInput {
  email: string;
  role: string;
}

function toInviteLinks(result: InviteResultResponse): InviteLink[] {
  return result.inviteLinks.map(({ email, url }) => ({ email, url }));
}

export const INVITE_STAFF_MUTATION_KEY = ['/v1/panel/staff/invite'] as const;

export function useInviteStaff() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationKey: INVITE_STAFF_MUTATION_KEY,
    mutationFn: async (input: InviteStaffInput) => toInviteLinks(await protoSend(
      'POST',
      '/v1/panel/staff/invite',
      InviteStaffRequestSchema,
      create(InviteStaffRequestSchema, input),
      InviteResultResponseSchema,
    )),
    onSuccess: async () => queryClient.invalidateQueries({ queryKey: STAFF_QUERY_KEY }),
  });
}

export function useResendInvitation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (invitationId: string) => toInviteLinks(await protoFetch(
      InviteResultResponseSchema,
      `/v1/panel/staff/invitations/${encodeURIComponent(invitationId)}/resend`,
      { method: 'POST' },
    )),
    onSuccess: async () => queryClient.invalidateQueries({ queryKey: STAFF_QUERY_KEY }),
  });
}

export type AcceptInvitationFailure = 'already-staff' | 'invalid-link' | 'unknown';

const HTTP_CONFLICT = 409;
const HTTP_TOO_MANY_REQUESTS = 429;

function isClientError(status: number): boolean {
  return status >= 400 && status < 500;
}

export function classifyAcceptInvitationFailure(error: unknown): AcceptInvitationFailure {
  if (!(error instanceof ApiHttpError)) return 'unknown';
  if (error.status === HTTP_CONFLICT) return 'already-staff';
  if (isClientError(error.status) && error.status !== HTTP_TOO_MANY_REQUESTS) return 'invalid-link';
  return 'unknown';
}

export function useAcceptInvitation() {
  return useMutation({
    mutationFn: async ({ token, username, password }: { token: string; username: string; password?: string }) => protoSend(
      'POST',
      '/v1/public/staff/invitations/accept',
      AcceptInvitationRequestSchema,
      create(AcceptInvitationRequestSchema, { token, username, ...optionalField('password', password) }),
      PanelAuthResponseSchema,
    ),
  });
}

export function useStaff({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: STAFF_QUERY_KEY,
    enabled,
    queryFn: async (): Promise<StaffListing> => {
      const response = await protoFetch(PanelStaffListResponseSchema, '/v1/panel/staff');
      return {
        staff: response.staff.map((member) => ({
          id: member.id,
          email: member.email,
          username: member.username,
          role: member.role,
          kind: staffMemberKindOf(member.kind),
          createdAt: new Date(toNum(member.createdAt)).toISOString(),
          ...optionalField('assignedMinecraftUuid', member.assignedMinecraftUuid || undefined),
          ...optionalField('assignedMinecraftUsername', member.assignedMinecraftUsername || undefined),
          allowedActions: staffActionsOf(member.allowedActions),
        })),
        grantableRoles: response.grantableRoles.map(({ id, name }) => ({ id, name })),
      };
    },
    staleTime: 1000 * 60 * 5,
  });
}

function toStaffRole(role: RoleResponse): StaffRole {
  return {
    id: role.id,
    name: role.name,
    description: role.description,
    permissions: role.permissions,
    isDefault: role.isDefault,
    order: role.order,
    userCount: role.userCount,
    updatedAt: millisToIso(role.updatedAt),
  };
}

function keepSavedRole(queryClient: QueryClient, response: RoleMutationResponse): StaffRole | null {
  if (response.role === undefined) return null;
  const saved = toStaffRole(response.role);
  queryClient.setQueryData<RolesResult>(ROLES_QUERY_KEY, (current) => current && {
    roles: [...current.roles.filter((role) => role.id !== saved.id), saved].toSorted((a, b) => a.order - b.order),
  });
  return saved;
}

export function useRoles({ enabled = true }: QueryGate = {}) {
  return useQuery<RolesResult>({
    queryKey: ROLES_QUERY_KEY,
    enabled,
    queryFn: async () => {
      const res = await protoFetch(PanelRoleListResponseSchema, ROLES_PATH);
      return { roles: res.roles.map(toStaffRole) };
    },
  });
}

export function usePermissions() {
  return useQuery<PermissionsResult>({
    queryKey: ['/v1/panel/roles/permissions'],
    queryFn: async () => {
      const res = await protoFetch(PermissionsResponseSchema, '/v1/panel/roles/permissions');
      return {
        permissions: res.permissions.flatMap(({ id, name, description, category, parentId }) =>
          isStaffPermissionCategory(category) ? [{ id, name, description, category, parentId: parentId ?? null }] : [],
        ),
        categories: res.categories,
      };
    },
  });
}

export interface RoleFields {
  name: string;
  description: string;
  permissions: string[];
}

export interface RoleUpdate extends RoleFields {
  id: string;
  expectedUpdatedAt: string;
}

const rolePath = (roleId: string): string => `${ROLES_PATH}/${encodeURIComponent(roleId)}`;

export function useCreateRole() {
  const queryClient = useQueryClient();
  return useInvalidatingMutation(ROLE_DEPENDENT_QUERY_KEYS, async (role: RoleFields) =>
    keepSavedRole(queryClient, await protoSend('POST', ROLES_PATH, RoleRequestSchema, create(RoleRequestSchema, role), RoleMutationResponseSchema)));
}

export function useUpdateRole() {
  const queryClient = useQueryClient();
  return useInvalidatingMutation(ROLE_DEPENDENT_QUERY_KEYS, async ({ id, expectedUpdatedAt, ...role }: RoleUpdate) =>
    keepSavedRole(queryClient, await protoSend(
      'PUT',
      rolePath(id),
      RoleRequestSchema,
      create(RoleRequestSchema, { ...role, expectedUpdatedAt: isoToMillis(expectedUpdatedAt) }),
      RoleMutationResponseSchema,
    )), { staleRecordCode: ROLE_CHANGED_CODE });
}

export function useDeleteRole() {
  return useInvalidatingMutation(ROLE_DEPENDENT_QUERY_KEYS, async (roleId: string) =>
    protoFetch(RoleMutationResponseSchema, rolePath(roleId), { method: 'DELETE' }));
}

export interface RoleOrderEntry {
  id: string;
  order: number;
}

export function useReorderRoles() {
  return useInvalidatingMutation(ROLE_DEPENDENT_QUERY_KEYS, async (roleOrder: RoleOrderEntry[]) =>
    protoSend(
      'POST',
      '/v1/panel/roles/reorder',
      ReorderRolesRequestSchema,
      create(ReorderRolesRequestSchema, { roleOrder }),
      RoleMutationResponseSchema,
    ));
}

export function useAssignMinecraftPlayer() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async ({
      email,
      minecraftUuid,
      minecraftUsername
    }: {
      email: string;
      minecraftUuid?: string;
      minecraftUsername?: string;
    }) =>
      protoSend(
        'PATCH',
        `/v1/panel/staff/${encodeURIComponent(email)}/minecraft-player`,
        AssignMinecraftPlayerRequestSchema,
        create(AssignMinecraftPlayerRequestSchema, { minecraftUuid, minecraftUsername }),
        StaffMutationResponseSchema,
      ),
    onSuccess: (_response, { email }) => {
      void queryClient.invalidateQueries({ queryKey: STAFF_QUERY_KEY });
      if (isSignedInEmail(queryClient, email)) void invalidateSignedInProfile(queryClient);
    },
  });
}

export function useRenameStaffMember() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ email, username }: { email: string; username: string }) => protoSend(
      'PATCH',
      `/v1/panel/staff/${encodeURIComponent(email)}/username`,
      RenameStaffRequestSchema,
      create(RenameStaffRequestSchema, { username }),
      StaffMutationResponseSchema,
    ),
    onSuccess: async (_response, { email }) => {
      if (isSignedInEmail(queryClient, email)) void invalidateSignedInProfile(queryClient);
      await invalidateQueryKeys(queryClient, STAFF_NAME_QUERY_KEYS);
    },
  });
}

export interface StaffRoleChange {
  staffId: string;
  role: string;
}

export function useChangeStaffRole() {
  return useInvalidatingMutation(ROLE_DEPENDENT_QUERY_KEYS, async ({ staffId, role }: StaffRoleChange) =>
    protoSend(
      'PATCH',
      `/v1/panel/staff/${encodeURIComponent(staffId)}/role`,
      UpdateStaffRoleRequestSchema,
      create(UpdateStaffRoleRequestSchema, { role }),
      StaffMutationResponseSchema,
    ));
}

export function useRemoveStaffMember() {
  return useInvalidatingMutation(ROLE_DEPENDENT_QUERY_KEYS, async (staffId: string) =>
    protoFetch(StaffMutationResponseSchema, `/v1/panel/staff/${encodeURIComponent(staffId)}`, { method: 'DELETE' }));
}
