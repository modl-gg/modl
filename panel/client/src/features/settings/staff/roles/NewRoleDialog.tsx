import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { refusalText } from '@/api/refusal-messages';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { toast } from '@/components/ui/use-toast';
import { ROLE_LIMITS } from '@/features/settings/limits';
import { useCreateRole, type StaffRole } from '@/features/settings/staff/members/staff';

interface NewRoleDialogProps {
  onCreated: (role: StaffRole) => void;
  onClose: () => void;
}

export function NewRoleDialog({ onCreated, onClose }: NewRoleDialogProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  const createRole = useCreateRole();
  const [name, setName] = useState('');
  const trimmedName = name.trim();
  const accepted = trimmedName !== '' && !createRole.isPending;

  const submit = () => {
    createRole.mutate({ name: trimmedName, description: '', permissions: [] }, {
      onSuccess: (role) => {
        onClose();
        if (role !== null) onCreated(role);
      },
      onError: (error) => {
        toast({ title: t('toast.error'), description: refusalText(error, t, t('settings.roles.saveRoleFailed')), variant: 'destructive' });
      },
    });
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{t('settings.roles.createNewRole')}</DialogTitle>
        </DialogHeader>
        <form
          id={`${fieldId}-form`}
          className="space-y-2"
          onSubmit={(event) => {
            event.preventDefault();
            if (accepted) submit();
          }}
        >
          <Label htmlFor={`${fieldId}-name`}>{t('settings.roles.roleName')}</Label>
          <Input
            id={`${fieldId}-name`}
            value={name}
            maxLength={ROLE_LIMITS.nameLength}
            placeholder={t('settings.roles.roleNamePlaceholder')}
            onChange={(event) => { setName(event.target.value); }}
          />
        </form>
        <DialogFooter>
          <Button type="button" variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
          <Button type="submit" form={`${fieldId}-form`} disabled={!accepted}>{t('settings.roles.createRole')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
