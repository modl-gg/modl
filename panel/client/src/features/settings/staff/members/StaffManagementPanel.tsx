import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Gamepad2, Link, Mail, Trash2, UserCog, UserPlus, X, type LucideIcon } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { GroupRow, GroupRows } from '@/components/ui/GroupList';
import { IconAction } from '@/components/ui/IconAction';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { Skeleton } from '@/components/ui/Skeleton';
import ChangeRoleModal from './ChangeRoleModal';
import InviteStaffModal from './InviteStaffModal';
import { InviteLinksDialog } from './InviteLinksDialog';
import { isPendingInvitation, useRemoveStaffMember, useResendInvitation, useStaff, type InviteLink, type StaffAction, type StaffMember } from '@/features/settings/staff/members/staff';
import { describeError } from '@/api/http-error';
import { useEmailDelivery } from '@/app/use-public-settings';
import AssignMinecraftPlayerModal from './AssignMinecraftPlayerModal';
import { SettingsPageAction, SettingsPageActionButton } from '../../layout/SettingsPageFrame';
import { toast } from '@/components/ui/use-toast';
import { useConfirmation } from '@/components/ui/use-confirmation';

interface MemberAction {
  id: StaffAction;
  icon: LucideIcon;
  label: string;
  destructive?: boolean;
  disabled?: boolean;
  run: () => void;
}

const StaffManagementPanel = () => {
  const { t } = useTranslation();
  const staff = useStaff();
  const [isInviteModalOpen, setIsInviteModalOpen] = useState(false);
  const [isChangeRoleModalOpen, setIsChangeRoleModalOpen] = useState(false);
  const [isAssignPlayerModalOpen, setIsAssignPlayerModalOpen] = useState(false);
  const [selectedStaffMember, setSelectedStaffMember] = useState<StaffMember | null>(null);
  const [inviteLinks, setInviteLinks] = useState<InviteLink[]>([]);
  const resendInvitation = useResendInvitation();
  const removeStaffMember = useRemoveStaffMember();
  const emailDelivery = useEmailDelivery();
  const confirmation = useConfirmation();

  const openChangeRoleModal = (member: StaffMember) => {
    setSelectedStaffMember(member);
    setIsChangeRoleModalOpen(true);
  };

  const openAssignPlayerModal = (member: StaffMember) => {
    setSelectedStaffMember(member);
    setIsAssignPlayerModalOpen(true);
  };

  const confirmRemove = async (member: StaffMember) => {
    const pending = isPendingInvitation(member);
    const confirmed = await confirmation.confirm({
      title: t('common.areYouSure'),
      description: pending
        ? t('settings.staff.cancelInvitationConfirm', { email: member.email })
        : t('settings.staff.removeStaffConfirm', { email: member.email }),
      action: pending ? t('settings.staff.cancelInvitation') : t('common.remove'),
      destructive: true,
    });
    if (!confirmed) return;
    removeStaffMember.mutate(member.id, {
      onError: (error) => {
        toast({
          title: t('toast.error'),
          description: describeError(error, t('settings.staff.removeStaffFailed')),
          variant: 'destructive',
        });
      },
    });
  };

  const handleResendInvitation = (staffId: string) => {
    resendInvitation.mutate(staffId, {
      onSuccess: (links) => {
        if (links.length > 0) {
          setInviteLinks(links);
          return;
        }
        toast({
          title: t('toast.success'),
          description: t('settings.staff.invitationResent'),
        });
      },
      onError: (error) => {
        const fallback = emailDelivery ? t('settings.staff.resendInvitationFailed') : t('settings.staff.createInvitationLinkFailed');
        toast({
          title: t('toast.error'),
          description: describeError(error, fallback),
          variant: 'destructive',
        });
      },
    });
  };

  const actionsOf = (member: StaffMember): MemberAction[] => [
    {
      id: 'resend-invitation',
      icon: emailDelivery ? Mail : Link,
      label: emailDelivery ? t('settings.staff.resendInvitation') : t('settings.staff.createInvitationLink'),
      disabled: resendInvitation.isPending,
      run: () => { handleResendInvitation(member.id); },
    },
    { id: 'cancel-invitation', icon: X, label: t('settings.staff.cancelInvitation'), destructive: true, run: () => { void confirmRemove(member); } },
    {
      id: 'assign-minecraft-player',
      icon: Gamepad2,
      label: member.assignedMinecraftUsername ? t('settings.staff.changeMinecraftPlayer') : t('settings.staff.assignMinecraftPlayer'),
      run: () => { openAssignPlayerModal(member); },
    },
    { id: 'change-role', icon: UserCog, label: t('settings.staff.changeRole'), run: () => { openChangeRoleModal(member); } },
    { id: 'remove', icon: Trash2, label: t('settings.staff.removeStaffMember'), destructive: true, run: () => { void confirmRemove(member); } },
  ];

  const memberActions = (member: StaffMember) => actionsOf(member).filter((action) => member.allowedActions.has(action.id));

  return (
    <>
      <div className="space-y-4">
        {staff.data !== undefined && staff.data.grantableRoles.length > 0 && (
          <SettingsPageAction>
            <SettingsPageActionButton icon={UserPlus} label={t('settings.staff.invite')} onClick={() => setIsInviteModalOpen(true)} />
          </SettingsPageAction>
        )}
        {staff.isLoadingError ? (
          <LoadFailure message={t('settings.staff.loadFailed')} retrying={staff.isFetching} onRetry={() => { void staff.refetch(); }} />
        ) : staff.data === undefined ? (
          <div className="space-y-4">
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
          </div>
        ) : staff.data.staff.length > 0 ? (
          <GroupRows>
            {staff.data.staff.map((member) => (
              <GroupRow
                key={member.id}
                title={member.email}
                meta={(
                  <>
                    <span className="shrink-0 text-xs text-muted-foreground">{member.role}</span>
                    {isPendingInvitation(member) && <Badge variant="secondary">{t('settings.staff.pendingInvitation')}</Badge>}
                  </>
                )}
                detail={member.assignedMinecraftUsername}
                actions={memberActions(member).map((action) => (
                  <IconAction
                    key={action.id}
                    icon={action.icon}
                    label={action.label}
                    destructive={action.destructive ?? false}
                    disabled={action.disabled ?? false}
                    onClick={action.run}
                  />
                ))}
              />
            ))}
          </GroupRows>
        ) : (
          <p className="py-8 text-center text-sm text-muted-foreground">{t('settings.staff.noStaffFound')}</p>
        )}
      </div>
      <InviteStaffModal
        isOpen={isInviteModalOpen}
        onClose={() => setIsInviteModalOpen(false)}
        onInviteLinks={setInviteLinks}
      />
      <InviteLinksDialog links={inviteLinks} onClose={() => setInviteLinks([])} />
      <ChangeRoleModal
        isOpen={isChangeRoleModalOpen}
        onClose={() => {
          setIsChangeRoleModalOpen(false);
          setSelectedStaffMember(null);
        }}
        staffMember={selectedStaffMember}
      />
      <AssignMinecraftPlayerModal
        isOpen={isAssignPlayerModalOpen}
        onClose={() => {
          setIsAssignPlayerModalOpen(false);
          setSelectedStaffMember(null);
        }}
        staffMember={selectedStaffMember}
      />
      {confirmation.dialog}
    </>
  );
};

export default StaffManagementPanel;
