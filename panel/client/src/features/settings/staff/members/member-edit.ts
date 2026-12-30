import type { StaffMember } from './staff.ts';

export interface AssignedPlayer {
  readonly uuid: string;
  readonly username: string;
}

export interface MemberEdit {
  role?: { from: string; to: string };
  player?: { from: string | undefined; to: AssignedPlayer | null };
}

export interface MemberChanges {
  role?: string;
  player?: AssignedPlayer | null;
}

type EditedMember = Pick<StaffMember, 'role' | 'assignedMinecraftUuid' | 'assignedMinecraftUsername'>;

export function assignedPlayerOf({ assignedMinecraftUuid: uuid, assignedMinecraftUsername: username }: EditedMember): AssignedPlayer | null {
  return uuid === undefined ? null : { uuid, username: username ?? uuid };
}

export function changesOf(member: EditedMember, { role, player }: MemberEdit): MemberChanges {
  return {
    ...(role?.from === member.role && role.to !== member.role && { role: role.to }),
    ...(player !== undefined
      && player.from === member.assignedMinecraftUuid
      && player.to?.uuid !== member.assignedMinecraftUuid
      && { player: player.to }),
  };
}

export function hasChanges(changes: MemberChanges): boolean {
  return changes.role !== undefined || changes.player !== undefined;
}
