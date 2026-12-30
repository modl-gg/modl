import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ChevronDown } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@/components/ui/Collapsible';

export function AdvancedSettings({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  return (
    <Collapsible className="group/advanced">
      <CollapsibleTrigger asChild>
        <Button type="button" variant="ghost" size="sm" className="-ml-3 group-has-[[aria-invalid=true]]/advanced:text-destructive-text">
          {t('common.advanced')}
          <ChevronDown className="h-4 w-4 transition-transform group-data-[state=open]/advanced:rotate-180" aria-hidden="true" />
        </Button>
      </CollapsibleTrigger>
      <CollapsibleContent forceMount className="space-y-3 pt-3 data-[state=closed]:hidden">{children}</CollapsibleContent>
    </Collapsible>
  );
}
