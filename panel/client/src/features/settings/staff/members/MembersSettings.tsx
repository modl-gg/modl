import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Mail, Plus } from 'lucide-react';
import { describeError } from '@/api/http-error';
import { usePermissions } from '@/app/session/use-permissions';
import { useEmailDelivery, useSignInMethod } from '@/app/use-public-settings';
import { IconAction } from '@/components/ui/IconAction';
import { ListColumns, ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { toast } from '@/components/ui/use-toast';
import { SettingsPageAction, SettingsPageActionButton } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { useConfirmedDeletion } from '../../layout/use-confirmed-deletion';
import { InviteLinksDialog } from './InviteLinksDialog';
import InviteStaffModal from './InviteStaffModal';
import { MemberDialog } from './MemberDialog';
import { useStaffSecurity, type StaffSecurityMember } from './staff-security';
import { isPendingInvitation, useRemoveStaffMember, useResendInvitation, useStaff, type InviteLink, type StaffMember } from './staff';

interface RowProps {
  member: StaffMember;
  onRemove: (member: StaffMember) => void;
}

interface MemberRowProps extends RowProps {
  security: StaffSecurityMember | undefined;
  onEdit: (member: StaffMember) => void;
}

function MemberRow({ member, security, onRemove, onEdit }: MemberRowProps) {
  const { t } = useTranslation();
  const editable = member.allowedActions.has('rename') || member.allowedActions.has('change-role') || member.allowedActions.has('assign-minecraft-player');
  const edit = () => { onEdit(member); };
  const signInMethod = useSignInMethod();
  const missing = [
    security?.hasPassword === false && signInMethod === 'password' && t('settings.staff.security.noPassword'),
    security?.hasSecondFactor === false && t('settings.staff.security.missingTwoFactor'),
  ].filter((factor) => factor !== false);

  return (
    <ListRow
      title={member.username}
      description={(
        <>
          <span className="block truncate">{member.email}</span>
          {missing.length > 0 && <span className="block">{missing.join(' · ')}</span>}
        </>
      )}
      onOpen={editable ? edit : undefined}
      column={<ListColumns><span>{member.role}</span><span>{member.assignedMinecraftUsername}</span></ListColumns>}
      actions={(
        <>
          {editable && <IconAction variant="secondary" icon={PencilSolid} label={t('settings.staff.editMember')} onClick={edit} />}
          {member.allowedActions.has('remove') && (
            <IconAction variant="secondary" icon={TrashSolid} label={t('settings.staff.removeStaffMember')} destructive onClick={() => { onRemove(member); }} />
          )}
        </>
      )}
    />
  );
}

function InvitationRow({ member, onRemove, onInviteLinks }: RowProps & { onInviteLinks: (links: InviteLink[]) => void }) {
  const { t } = useTranslation();
  const emailDelivery = useEmailDelivery();
  const resendInvitation = useResendInvitation();

  const resend = () => {
    resendInvitation.mutate(member.id, {
      onSuccess: (links) => {
        if (links.length > 0) onInviteLinks(links);
        else toast({ title: t('toast.success'), description: t('settings.staff.invitationResent') });
      },
      onError: (error) => {
        const fallback = emailDelivery ? t('settings.staff.resendInvitationFailed') : t('settings.staff.createInvitationLinkFailed');
        toast({ title: t('toast.error'), description: describeError(error, fallback), variant: 'destructive' });
      },
    });
  };

  return (
    <ListRow
      title={member.email}
      column={member.role}
      actions={(
        <>
          {member.allowedActions.has('resend-invitation') && (
            <IconAction
              variant="secondary"
              icon={emailDelivery ? Mail : Link}
              label={emailDelivery ? t('settings.staff.resendInvitation') : t('settings.staff.createInvitationLink')}
              disabled={resendInvitation.isPending}
              onClick={resend}
            />
          )}
          {member.allowedActions.has('cancel-invitation') && (
            <IconAction variant="secondary" icon={TrashSolid} label={t('settings.staff.cancelInvitation')} destructive onClick={() => { onRemove(member); }} />
          )}
        </>
      )}
    />
  );
}

export default function MembersSettings() {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const staff = useStaff();
  const security = useStaffSecurity({ enabled: isSuperAdmin });
  const removeStaffMember = useRemoveStaffMember();
  const [isInviting, setIsInviting] = useState(false);
  const [inviteLinks, setInviteLinks] = useState<InviteLink[]>([]);
  const [editedId, setEditedId] = useState<string | null>(null);
  const removal = useConfirmedDeletion<StaffMember>({
    request: (member) => (isPendingInvitation(member)
      ? {
          title: t('settings.staff.cancelInvitation'),
          description: t('settings.staff.cancelInvitationConfirm', { email: member.email }),
          action: t('settings.staff.cancelInvitation'),
        }
      : {
          title: t('settings.staff.removeStaffMember'),
          description: t('settings.staff.removeStaffConfirm', { email: member.email }),
          action: t('common.remove'),
        }),
    describeFailure: (error) => describeError(error, t('settings.staff.removeStaffFailed')),
    remove: async ({ id }) => removeStaffMember.mutateAsync(id),
  });

  if (staff.data === undefined) return <SettingsLoadPlaceholder loads={[staff]} failureMessage={t('settings.staff.loadFailed')} />;

  const members = staff.data.staff.filter((member) => !isPendingInvitation(member));
  const invitations = staff.data.staff.filter(isPendingInvitation);
  const edited = members.find((member) => member.id === editedId);

  return (
    <div className="space-y-9">
      {staff.data.grantableRoles.length > 0 && (
        <SettingsPageAction>
          <SettingsPageActionButton icon={Plus} label={t('settings.staff.invite')} onClick={() => { setIsInviting(true); }} />
        </SettingsPageAction>
      )}
      {security.isLoadingError && <SettingsLoadPlaceholder loads={[security]} />}
      <ListGroup
        title={t('settings.pages.members')}
        count={members.length}
        column={<ListColumns><span>{t('settings.staff.role')}</span><span>{t('settings.staff.username')}</span></ListColumns>}
      >
        <ListRows>
          {members.map((member) => (
            <MemberRow key={member.id} member={member} security={security.data?.find(({ staffId }) => staffId === member.id)} onRemove={removal.requestDeletion} onEdit={({ id }) => { setEditedId(id); }} />
          ))}
        </ListRows>
      </ListGroup>
      {invitations.length > 0 && (
        <ListGroup title={t('settings.staff.invitations')} count={invitations.length}>
          <ListRows>
            {invitations.map((member) => (
              <InvitationRow key={member.id} member={member} onRemove={removal.requestDeletion} onInviteLinks={setInviteLinks} />
            ))}
          </ListRows>
        </ListGroup>
      )}
      <InviteStaffModal isOpen={isInviting} onClose={() => { setIsInviting(false); }} onInviteLinks={setInviteLinks} />
      <InviteLinksDialog links={inviteLinks} onClose={() => { setInviteLinks([]); }} />
      {edited !== undefined && <MemberDialog key={edited.id} member={edited} listing={staff.data} onClose={() => { setEditedId((current) => (current === edited.id ? null : current)); }} />}
      {removal.dialog}
    </div>
  );
}
