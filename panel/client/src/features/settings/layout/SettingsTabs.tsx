import { useState, type ReactNode } from 'react';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { SettingsSaveGroup, useInvalidSaveGroups } from '../save/SettingsSaveScope';

export interface SettingsTab {
  id: string;
  label: string;
  invalid?: boolean;
  disabled?: boolean;
  content: ReactNode;
}

export function SettingsTabs({ tabs }: { tabs: readonly SettingsTab[] }) {
  const invalidGroups = useInvalidSaveGroups();
  const [chosen, setChosen] = useState<string>();
  const enabled = tabs.filter((tab) => tab.disabled !== true);
  const shown = enabled.find((tab) => tab.id === chosen) ?? enabled[0];
  if (chosen !== undefined && chosen !== shown?.id) setChosen(undefined);
  return (
    <Tabs value={shown?.id ?? ''} onValueChange={setChosen}>
      <TabsList>
        {tabs.map(({ id, label, invalid = false, disabled }) => (
          <TabsTrigger key={id} value={id} disabled={disabled} invalid={invalid || invalidGroups.has(id)}>{label}</TabsTrigger>
        ))}
      </TabsList>
      {tabs.map(({ id, disabled = false, content }) => (
        <TabsContent key={id} value={id} forceMount className="mt-7 data-[state=inactive]:hidden">
          <SettingsSaveGroup name={id}>{!disabled && content}</SettingsSaveGroup>
        </TabsContent>
      ))}
    </Tabs>
  );
}
