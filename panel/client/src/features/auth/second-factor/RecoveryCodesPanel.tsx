import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';

export function RecoveryCodesPanel({ codes, onSaved }: { codes: readonly string[]; onSaved: () => void }) {
  const { t } = useTranslation();

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">{t('settings.authenticator.codesDesc')}</p>
      <ul className="grid grid-cols-2 gap-1 rounded-md bg-field px-3 py-2 font-mono text-sm">
        {codes.map((code) => <li key={code}>{code}</li>)}
      </ul>
      <div className="flex items-center justify-end gap-2">
        <CopyButton
          value={codes.join('\n')}
          label={t('settings.authenticator.copyCodes')}
          failureMessage={t('settings.authenticator.copyFailed')}
        />
        <Button type="button" onClick={onSaved}>{t('settings.authenticator.codesSaved')}</Button>
      </div>
    </div>
  );
}
