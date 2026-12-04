import React, { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { Field } from '@/components/ui/field';
import { useToast } from '@/hooks/use-toast';
import { useChangeStaffRole, useRoles, type StaffMember } from '@/hooks/data/staff';
import { SUPER_ADMIN_ROLE, usePermissions } from '@/hooks/use-permissions';
import { describeError } from '@/lib/http-error';

interface RoleSelection {
  staffId: string;
  baseRole: string;
  role: string;
}

interface ChangeRoleModalProps {
  isOpen: boolean;
  onClose: () => void;
  staffMember: Pick<StaffMember, 'id' | 'email' | 'role'> | null;
}

const ChangeRoleModal: React.FC<ChangeRoleModalProps> = ({ isOpen, onClose, staffMember }) => {
  const { t } = useTranslation();
  const { toast } = useToast();
  const changeStaffRole = useChangeStaffRole();
  const [roleSelection, setRoleSelection] = useState<RoleSelection | null>(null);

  const { data: rolesData } = useRoles();
  const { grantableRolesOf } = usePermissions();

  const availableRoles = grantableRolesOf(rolesData?.roles ?? []);
  const selectedRole = roleSelection !== null
    && roleSelection.staffId === staffMember?.id
    && roleSelection.baseRole === staffMember.role
    ? roleSelection.role
    : staffMember?.role ?? '';

  const handleClose = () => {
    setRoleSelection(null);
    onClose();
  };

  const handleRoleChange = () => {
    if (!staffMember || !selectedRole) return;

    if (staffMember.role === SUPER_ADMIN_ROLE) {
      toast({
        title: t('toast.error'),
        description: t('settings.staff.superAdminRoleCannotBeChanged'),
        variant: 'destructive',
      });
      return;
    }

    changeStaffRole.mutate({ staffId: staffMember.id, role: selectedRole }, {
      onSuccess: handleClose,
      onError: (error) => {
        toast({
          title: t('toast.error'),
          description: describeError(error, t('settings.staff.changeRoleFailed')),
          variant: 'destructive',
        });
      },
    });
  };

  if (!staffMember) return null;

  return (
    <AlertDialog open={isOpen} onOpenChange={handleClose}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t('settings.staff.changeRoleFor', { email: staffMember.email })}</AlertDialogTitle>
          <AlertDialogDescription>
            {staffMember.role === SUPER_ADMIN_ROLE
              ? t('settings.staff.superAdminRoleCannotBeChanged')
              : t('settings.staff.selectNewRole')}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <Field label={t('settings.staff.role')} className="py-4">
          {(control) => (
            <Select
              value={selectedRole}
              onValueChange={(value) => setRoleSelection({ staffId: staffMember.id, baseRole: staffMember.role, role: value })}
              disabled={availableRoles.length === 0 || staffMember.role === SUPER_ADMIN_ROLE}
            >
              <SelectTrigger {...control}>
                <SelectValue placeholder={t('settings.staff.selectRole')} />
              </SelectTrigger>
              <SelectContent>
                {availableRoles.map((role) => (
                  <SelectItem key={role.id} value={role.name}>
                    {role.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <AlertDialogFooter>
          <AlertDialogCancel onClick={handleClose}>{t('common.cancel')}</AlertDialogCancel>
          <AlertDialogAction
            onClick={handleRoleChange}
            disabled={!selectedRole || selectedRole === staffMember.role || staffMember.role === SUPER_ADMIN_ROLE}
          >
            {t('common.confirm')}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
};

export default ChangeRoleModal;