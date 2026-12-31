import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { Dialog, DialogDescription, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import type { PasswordResetLink } from './staff-security';

export function PasswordResetLinkDialog({ link, onClose }: { link: PasswordResetLink | null; onClose: () => void }) {
  const { t } = useTranslation();

  return (
    <Dialog open={link !== null} onOpenChange={(open) => { if (!open) onClose(); }}>
      <EditorDialogContent>
        <DialogHeader>
          <DialogTitle>{t('settings.staff.security.linkTitle')}</DialogTitle>
          <DialogDescription>{t('settings.staff.security.linkDesc', { email: link?.email ?? '' })}</DialogDescription>
        </DialogHeader>
        {link !== null && (
          <div className="flex items-center gap-2">
            <code className="flex-1 break-all rounded-md bg-field px-3 py-2 font-mono text-sm">{link.url}</code>
            <CopyButton
              value={link.url}
              label={t('settings.staff.security.copy')}
              failureMessage={t('settings.staff.security.copyFailed')}
            />
          </div>
        )}
        <DialogFooter>
          <Button type="button" variant="secondary" onClick={onClose}>{t('common.close')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
