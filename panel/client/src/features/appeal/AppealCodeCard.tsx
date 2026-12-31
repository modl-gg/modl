import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardFooter, CardHeader, CardTitle } from '@/components/ui/Card';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import type { AppealCodeOffer } from '@/features/appeal/appeals';

const MILLIS_PER_SECOND = 1_000;
const CODE_INPUT_MAX_LENGTH = 16;

function whereToLook({ shownInChat, rejoinNeeded }: AppealCodeOffer) {
  if (!shownInChat) return 'appeals.code.onBanScreen';
  return rejoinNeeded ? 'appeals.code.afterRejoin' : 'appeals.code.inChat';
}

interface AppealCodeCardProps {
  readonly offer: AppealCodeOffer;
  readonly refusedAsExpired: boolean;
  readonly failure: string | null;
  readonly isSending: boolean;
  readonly isRenewing: boolean;
  readonly onEdit: () => void;
  readonly onSend: (code: string) => void;
  readonly onRenew: () => void;
  readonly onBack: () => void;
}

export function AppealCodeCard({
  offer, refusedAsExpired, failure, isSending, isRenewing, onEdit, onSend, onRenew, onBack,
}: AppealCodeCardProps) {
  const { t } = useTranslation();
  const { validForSeconds } = offer;
  const [code, setCode] = useState('');
  const [timeIsUp, setTimeIsUp] = useState(false);
  const expired = refusedAsExpired || (timeIsUp && !isSending);
  const typedCode = code.trim();

  useEffect(() => {
    const timer = setTimeout(() => { setTimeIsUp(true); }, validForSeconds * MILLIS_PER_SECOND);
    return () => { clearTimeout(timer); };
  }, [validForSeconds]);

  const submit = () => {
    if (expired) {
      if (!isRenewing) onRenew();
    } else if (typedCode !== '' && !isSending) {
      onSend(typedCode);
    }
  };

  return (
    <Card data-modl="form-card" className="shadow-card">
      <form data-modl="form" onSubmit={(event) => {
        event.preventDefault();
        submit();
      }}>
        <CardHeader>
          <CardTitle data-modl="form-title">{t('appeals.submitAppeal')}</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {expired ? (
            <p role="alert">{t('appeals.code.expired')}</p>
          ) : (
            <>
              <p role="status">{t(whereToLook(offer))}</p>
              <div data-modl="form-field">
                <Field label={t('appeals.code.label')} error={failure}>
                  {(control) => (
                    <Input
                      {...control}
                      value={code}
                      autoComplete="one-time-code"
                      autoCapitalize="characters"
                      autoCorrect="off"
                      spellCheck={false}
                      enterKeyHint="send"
                      maxLength={CODE_INPUT_MAX_LENGTH}
                      className="font-mono uppercase tracking-widest"
                      onChange={(event) => {
                        setCode(event.target.value);
                        onEdit();
                      }}
                    />
                  )}
                </Field>
              </div>
            </>
          )}
        </CardContent>
        <CardFooter className="gap-2">
          <Button type="button" variant="secondary" disabled={isSending} onClick={onBack}>{t('common.back')}</Button>
          {expired ? (
            <Button data-modl="submit-button" type="submit" className="flex-1" disabled={isRenewing}>{t('appeals.code.renew')}</Button>
          ) : (
            <Button data-modl="submit-button" type="submit" className="flex-1" disabled={typedCode === '' || isSending}>
              {isSending ? t('playerTicket.submitting') : t('appeals.submitAppeal')}
            </Button>
          )}
        </CardFooter>
      </form>
    </Card>
  );
}
