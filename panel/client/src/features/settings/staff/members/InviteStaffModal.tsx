import { useIsMutating } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  Dialog,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  EditorDialogContent,
} from '@/components/ui/Dialog';
import { INVITE_STAFF_MUTATION_KEY, type InviteLink } from '@/features/settings/staff/members/staff';
import { InviteStaffForm, useInviteCopy } from './InviteStaffForm';

interface InviteStaffModalProps {
  isOpen: boolean;
  onClose: () => void;
  onInviteLinks: (links: InviteLink[]) => void;
}

const InviteStaffModal = ({ isOpen, onClose, onInviteLinks }: InviteStaffModalProps) => {
  const { t } = useTranslation();
  const copy = useInviteCopy();
  const inviting = useIsMutating({ mutationKey: INVITE_STAFF_MUTATION_KEY }) > 0;

  const close = () => {
    if (inviting) return;
    onClose();
  };

  const invited = (links: InviteLink[]) => {
    onClose();
    if (links.length > 0) onInviteLinks(links);
  };

  return (
    <Dialog open={isOpen} onOpenChange={(open) => { if (!open) close(); }}>
      <EditorDialogContent>
        <DialogHeader>
          <DialogTitle>{t('settings.staff.inviteNewStaffMember')}</DialogTitle>
          <DialogDescription>{copy.description}</DialogDescription>
        </DialogHeader>
        <InviteStaffForm onInvited={invited} onCancel={close} />
      </EditorDialogContent>
    </Dialog>
  );
};

export default InviteStaffModal;
