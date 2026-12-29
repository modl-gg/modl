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
} from '@/components/ui/AlertDialog';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { Field } from '@/components/ui/Field';
import { toast } from '@/components/ui/use-toast';
import { useChangeStaffRole, useStaff, type StaffMember } from '@/features/settings/staff/members/staff';
import { describeError } from '@/api/http-error';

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
  const changeStaffRole = useChangeStaffRole();
  const [roleSelection, setRoleSelection] = useState<RoleSelection | null>(null);

  const staff = useStaff();
  const grantableRoles = staff.data?.grantableRoles ?? [];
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
          <AlertDialogDescription>{t('settings.staff.selectNewRole')}</AlertDialogDescription>
        </AlertDialogHeader>
        <Field label={t('settings.staff.role')} className="py-4">
          {(control) => (
            <Select
              value={selectedRole}
              onValueChange={(value) => setRoleSelection({ staffId: staffMember.id, baseRole: staffMember.role, role: value })}
              disabled={grantableRoles.length === 0}
            >
              <SelectTrigger {...control}>
                <SelectValue placeholder={t('settings.staff.selectRole')} />
              </SelectTrigger>
              <SelectContent>
                {grantableRoles.map((role) => (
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
            disabled={!selectedRole || selectedRole === staffMember.role}
          >
            {t('common.confirm')}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
};

export default ChangeRoleModal;