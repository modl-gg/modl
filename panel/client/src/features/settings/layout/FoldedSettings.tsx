import type { ReactNode } from 'react';
import { ChevronDown } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@/components/ui/Collapsible';

export function FoldedSettings({ label, children }: { label: string; children: ReactNode }) {
  return (
    <Collapsible className="group/fold">
      <CollapsibleTrigger asChild>
        <Button type="button" variant="ghost" size="sm" className="-ml-3 group-has-[[aria-invalid=true]]/fold:text-destructive-text">
          {label}
          <ChevronDown className="h-4 w-4 transition-transform group-data-[state=open]/fold:rotate-180" aria-hidden="true" />
        </Button>
      </CollapsibleTrigger>
      <CollapsibleContent forceMount className="space-y-3 pt-3 data-[state=closed]:hidden">{children}</CollapsibleContent>
    </Collapsible>
  );
}
