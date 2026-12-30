import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';

interface SettingsEditorDialogProps {
  title: string;
  complete: boolean;
  readOnly: boolean;
  onSave: () => void;
  onClose: () => void;
  children: ReactNode;
}

export function SettingsEditorDialog({ title, complete, readOnly, onSave, onClose, children }: SettingsEditorDialogProps) {
  const { t } = useTranslation();
  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <EditorDialogContent className="max-w-xl" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        <fieldset disabled={readOnly} className="min-w-0 space-y-6">{children}</fieldset>
        {!readOnly && (
          <DialogFooter className="mt-4">
            <Button variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
            <Button disabled={!complete} onClick={onSave}>{t('common.save')}</Button>
          </DialogFooter>
        )}
      </EditorDialogContent>
    </Dialog>
  );
}
