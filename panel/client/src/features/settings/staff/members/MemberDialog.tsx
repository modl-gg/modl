import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { describeError } from '@/api/http-error';
import { usePermissions } from '@/app/session/use-permissions';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { toast } from '@/components/ui/use-toast';
import { MemberSecurity } from './MemberSecurity';
import { isOpenPlayerSearch, MinecraftPlayerField } from './MinecraftPlayerField';
import { assignedPlayerOf, changesOf, hasChanges, type MemberEdit } from './member-edit';
import { useCreatePasswordResetLink, useResetSecondFactor } from './staff-security';
import { useAssignMinecraftPlayer, useChangeStaffRole, type StaffListing, type StaffMember } from './staff';

interface MemberDialogProps {
  member: StaffMember;
  listing: StaffListing;
  onClose: () => void;
}

export function MemberDialog({ member, listing, onClose }: MemberDialogProps) {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const roleId = useId();
  const changeRole = useChangeStaffRole();
  const assignPlayer = useAssignMinecraftPlayer();
  const createLink = useCreatePasswordResetLink();
  const resetFactor = useResetSecondFactor();
  const [edit, setEdit] = useState<MemberEdit>({});
  const changes = changesOf(member, edit);
  const role = changes.role ?? member.role;
  const [saving, setSaving] = useState(false);
  const busy = saving || createLink.isPending || resetFactor.isPending;

  const attempt = async (send: () => Promise<unknown>, failure: string): Promise<boolean> => {
    try {
      await send();
      return true;
    } catch (error) {
      toast({ title: t('toast.saveFailed'), description: describeError(error, failure), variant: 'destructive' });
      return false;
    }
  };

  const saveChanges = async (): Promise<boolean> => {
    const { role: newRole, player } = changes;
    if (player !== undefined) {
      const assignment = { email: member.email, ...(player !== null && { minecraftUuid: player.uuid, minecraftUsername: player.username }) };
      if (!(await attempt(async () => assignPlayer.mutateAsync(assignment), t('settings.staff.failedToAssignPlayer')))) return false;
    }
    return newRole === undefined || attempt(async () => changeRole.mutateAsync({ staffId: member.id, role: newRole }), t('settings.staff.changeRoleFailed'));
  };

  const save = async () => {
    setSaving(true);
    const saved = await saveChanges();
    setSaving(false);
    if (saved) onClose();
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open && !busy) onClose(); }}>
      <EditorDialogContent
        className="max-w-md"
        aria-describedby={undefined}
        onEscapeKeyDown={(event) => { if (isOpenPlayerSearch(event.target)) event.preventDefault(); }}
      >
        <DialogHeader>
          <DialogTitle>{member.username}</DialogTitle>
        </DialogHeader>
        <div className="space-y-6">
          {member.allowedActions.has('change-role') && (
            <div className="space-y-2">
              <Label htmlFor={roleId}>{t('settings.staff.role')}</Label>
              <Select
                value={listing.grantableRoles.some(({ name }) => name === role) ? role : ''}
                onValueChange={(to) => { setEdit((current) => ({ ...current, role: { from: member.role, to } })); }}
              >
                <SelectTrigger id={roleId}><SelectValue placeholder={role} /></SelectTrigger>
                <SelectContent>
                  {listing.grantableRoles.map(({ id, name }) => <SelectItem key={id} value={name}>{name}</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
          )}
          {member.allowedActions.has('assign-minecraft-player') && (
            <MinecraftPlayerField
              player={changes.player === undefined ? assignedPlayerOf(member) : changes.player}
              isTaken={(uuid) => listing.staff.some((other) => other.id !== member.id && other.assignedMinecraftUuid === uuid)}
              onChange={(to) => { setEdit((current) => ({ ...current, player: { from: member.assignedMinecraftUuid, to } })); }}
            />
          )}
          {isSuperAdmin && <MemberSecurity staffId={member.id} createLink={createLink} resetFactor={resetFactor} />}
        </div>
        <DialogFooter className="mt-4">
          <Button variant="secondary" disabled={busy} onClick={onClose}>{t('common.cancel')}</Button>
          <Button disabled={busy || !hasChanges(changes)} onClick={() => { void save(); }}>{t('common.save')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
