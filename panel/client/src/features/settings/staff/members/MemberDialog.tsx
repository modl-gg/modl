import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { apiErrorCode, describeError } from '@/api/http-error';
import { usePermissions } from '@/app/session/use-permissions';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { toast } from '@/components/ui/use-toast';
import { profileRejectionKey } from '@/features/auth/auth-errors';
import { DISPLAY_NAME_MAX_LENGTH, isValidDisplayName } from '@/features/auth/display-name';
import { MemberSecurity } from './MemberSecurity';
import { isOpenPlayerSearch, MinecraftPlayerField } from './MinecraftPlayerField';
import { assignedPlayerOf, changesOf, hasChanges, typedNameOf, type MemberEdit } from './member-edit';
import { useCreatePasswordResetLink, useResetSecondFactor } from './staff-security';
import { useAssignMinecraftPlayer, useChangeStaffRole, useRenameStaffMember, type StaffListing, type StaffMember } from './staff';

interface MemberDialogProps {
  member: StaffMember;
  listing: StaffListing;
  onClose: () => void;
}

export function MemberDialog({ member, listing, onClose }: MemberDialogProps) {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const roleId = useId();
  const rename = useRenameStaffMember();
  const changeRole = useChangeStaffRole();
  const assignPlayer = useAssignMinecraftPlayer();
  const createLink = useCreatePasswordResetLink();
  const resetFactor = useResetSecondFactor();
  const [edit, setEdit] = useState<MemberEdit>({});
  const changes = changesOf(member, edit);
  const role = changes.role ?? member.role;
  const [saving, setSaving] = useState(false);
  const nameRefused = changes.username !== undefined && !isValidDisplayName(changes.username);
  const busy = saving || createLink.isPending || resetFactor.isPending;

  const refusalOf = (error: unknown, failure: string): string => {
    const rejectionKey = profileRejectionKey(apiErrorCode(error));
    return rejectionKey === null ? describeError(error, failure) : t(rejectionKey);
  };

  const attempt = async (send: () => Promise<unknown>, failure: string): Promise<boolean> => {
    try {
      await send();
      return true;
    } catch (error) {
      toast({ title: t('toast.saveFailed'), description: refusalOf(error, failure), variant: 'destructive' });
      return false;
    }
  };

  const saveChanges = async (): Promise<boolean> => {
    const { username, role: newRole, player } = changes;
    if (username !== undefined) {
      if (!(await attempt(async () => rename.mutateAsync({ email: member.email, username }), t('settings.staff.renameFailed')))) return false;
    }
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
          {member.allowedActions.has('rename') && (
            <Field label={t('settings.panelDisplayName')} error={nameRefused && t('settings.profileRejected.displayNameInvalid')}>
              {(control) => (
                <Input
                  {...control}
                  value={typedNameOf(member, edit)}
                  maxLength={DISPLAY_NAME_MAX_LENGTH}
                  autoComplete="off"
                  onChange={(event) => {
                    const to = event.target.value;
                    setEdit((current) => ({ ...current, username: { from: member.username, to } }));
                  }}
                />
              )}
            </Field>
          )}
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
          <Button disabled={busy || nameRefused || !hasChanges(changes)} onClick={() => { void save(); }}>{t('common.save')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
