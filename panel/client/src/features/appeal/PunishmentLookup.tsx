import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Card, CardContent } from '@/components/ui/Card';
import { Form, FormControl, FormDescription, FormField, FormItem, FormLabel, FormMessage } from '@/components/ui/Form';
import { Input } from '@/components/ui/Input';
import { typedPunishmentId } from '@/features/appeal/punishment-id';
import { z } from '@/lib/zod';

const PUNISHMENT_ID_MIN_LENGTH = 6;

function lookupSchema(tooShort: string) {
  return z.object({ banId: z.string().min(PUNISHMENT_ID_MIN_LENGTH, { error: tooShort }) });
}

type LookupValues = z.infer<ReturnType<typeof lookupSchema>>;

interface PunishmentLookupProps {
  readonly failure: string | null;
  readonly found: boolean;
  readonly isLoading: boolean;
  readonly onEdit: () => void;
  readonly onLookUp: (punishmentId: string) => Promise<void>;
}

export function PunishmentLookup({ failure, found, isLoading, onEdit, onLookUp }: PunishmentLookupProps) {
  const { t } = useTranslation();
  const form = useForm<LookupValues>({
    resolver: zodResolver(lookupSchema(t('appeals.validation.banIdTooShort', { count: PUNISHMENT_ID_MIN_LENGTH }))),
    defaultValues: { banId: '' },
  });
  const submit = form.handleSubmit(async ({ banId }) => onLookUp(typedPunishmentId(banId)));

  return (
    <Card data-modl="appeal-lookup" className="shadow-card">
      <CardContent className="pt-6">
        <Form {...form}>
          <form data-modl="form" onSubmit={(event) => { void submit(event); }} className="space-y-4">
            <FormField
              control={form.control}
              name="banId"
              render={({ field }) => (
                <FormItem data-modl="form-field">
                  <FormLabel>{t('appeals.punishmentId')}</FormLabel>
                  <FormControl>
                    <Input
                      {...field}
                      placeholder={t('appeals.punishmentIdPlaceholder')}
                      className={`font-mono ${failure === null ? '' : 'border-destructive'}`}
                      aria-invalid={failure !== null}
                      autoCapitalize="off"
                      autoCorrect="off"
                      spellCheck={false}
                      disabled={isLoading}
                      onChange={(event) => {
                        field.onChange(event);
                        onEdit();
                      }}
                    />
                  </FormControl>
                  <FormDescription>{t('appeals.punishmentIdDesc')}</FormDescription>
                  <FormMessage />
                  {failure !== null && <p className="text-sm font-medium text-destructive-text">{failure}</p>}
                </FormItem>
              )}
            />

            <Button data-modl="submit-button" type="submit" variant={found ? 'outline' : 'default'} className="w-full" disabled={isLoading}>
              {isLoading ? t('appeals.searching') : t('appeals.checkStatus')}
            </Button>
          </form>
        </Form>
      </CardContent>
    </Card>
  );
}
