import type { ReactNode } from 'react';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';

interface ReportTab<T extends string> {
  value: T;
  label: string;
}

interface ReportTabsProps<T extends string> {
  tabs: readonly ReportTab<T>[];
  value: T;
  onChange: (value: T) => void;
  label: string;
  children: ReactNode;
}

export function ReportTabs<T extends string>({ tabs, value, onChange, label, children }: ReportTabsProps<T>) {
  const select = (next: string) => {
    const tab = tabs.find((candidate) => candidate.value === next);
    if (tab !== undefined) onChange(tab.value);
  };

  return (
    <Tabs value={value} onValueChange={select} className="space-y-8">
      <TabsList aria-label={label}>
        {tabs.map((tab) => (
          <TabsTrigger key={tab.value} value={tab.value}>{tab.label}</TabsTrigger>
        ))}
      </TabsList>
      <TabsContent value={value} className="mt-0">
        {children}
      </TabsContent>
    </Tabs>
  );
}
