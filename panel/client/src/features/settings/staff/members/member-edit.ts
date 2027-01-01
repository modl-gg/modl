import { storedDisplayName } from '@/features/auth/display-name.ts';
import type { StaffMember } from './staff.ts';

export interface AssignedPlayer {
  readonly uuid: string;
  readonly username: string;
}

export interface MemberEdit {
  username?: { from: string; to: string };
  role?: { from: string; to: string };
  player?: { from: string | undefined; to: AssignedPlayer | null };
}

export interface MemberChanges {
  username?: string;
  role?: string;
  player?: AssignedPlayer | null;
}

type EditedMember = Pick<StaffMember, 'username' | 'role' | 'assignedMinecraftUuid' | 'assignedMinecraftUsername'>;

export function assignedPlayerOf({ assignedMinecraftUuid: uuid, assignedMinecraftUsername: username }: EditedMember): AssignedPlayer | null {
  return uuid === undefined ? null : { uuid, username: username ?? uuid };
}

export function typedNameOf(member: Pick<EditedMember, 'username'>, { username }: MemberEdit): string {
  return username?.from === member.username ? username.to : member.username;
}

export function changesOf(member: EditedMember, edit: MemberEdit): MemberChanges {
  const { role, player } = edit;
  const name = storedDisplayName(typedNameOf(member, edit));
  return {
    ...(name !== storedDisplayName(member.username) && { username: name }),
    ...(role?.from === member.role && role.to !== member.role && { role: role.to }),
    ...(player !== undefined
      && player.from === member.assignedMinecraftUuid
      && player.to?.uuid !== member.assignedMinecraftUuid
      && { player: player.to }),
  };
}

export function hasChanges(changes: MemberChanges): boolean {
  return changes.username !== undefined || changes.role !== undefined || changes.player !== undefined;
}
