import { useTranslation } from 'react-i18next';
import { describeError } from '@/api/http-error';
import { useDeleteRole, type StaffRole } from '@/features/settings/staff/members/staff';
import { useConfirmedDeletion } from '../../layout/use-confirmed-deletion';
import { isRoleInUseError } from './role-delete';

export function useRoleDeletion() {
  const { t } = useTranslation();
  const deleteRole = useDeleteRole();
  const deletion = useConfirmedDeletion<StaffRole>({
    request: ({ name }) => ({ title: t('settings.roles.deleteRoleTitle'), description: t('settings.roles.deleteRoleConfirm', { name }) }),
    describeFailure: (error) => (isRoleInUseError(error)
      ? t('settings.roles.deleteRoleInUse')
      : describeError(error, t('settings.roles.deleteRoleFailed'))),
    remove: async ({ id }) => deleteRole.mutateAsync(id),
  });
  return { ...deletion, isDeleting: deleteRole.isPending };
}
