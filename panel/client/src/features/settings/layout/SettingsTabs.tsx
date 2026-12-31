import { createContext, use, useState, type ReactNode } from 'react';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { isRenderable } from '@/components/ui/renderable';
import { cn } from '@/lib/utils';
import { SettingsPageAction } from './SettingsPageFrame';
import { SettingsSaveGroup, useInvalidSaveGroups } from '../save/SettingsSaveScope';

export interface SettingsTab {
  id: string;
  label: string;
  invalid?: boolean;
  disabled?: boolean;
  action?: ReactNode;
  content: ReactNode;
}

const OpenTabContext = createContext<(id: string) => void>(() => undefined);

export function SettingsTabLink({ tab, children }: { tab: string; children: string }) {
  const openTab = use(OpenTabContext);
  return <button type="button" className="underline underline-offset-2 hover:text-foreground" onClick={() => { openTab(tab); }}>{children}</button>;
}

export function SettingsTabs({ tabs }: { tabs: readonly SettingsTab[] }) {
  const invalidGroups = useInvalidSaveGroups();
  const [chosen, setChosen] = useState<string>();
  const enabled = tabs.filter((tab) => tab.disabled !== true);
  const shown = enabled.find((tab) => tab.id === chosen) ?? enabled[0];
  if (chosen !== undefined && chosen !== shown?.id) setChosen(undefined);
  return (
    <Tabs value={shown?.id ?? ''} onValueChange={setChosen}>
      {isRenderable(shown?.action) && <SettingsPageAction>{shown?.action}</SettingsPageAction>}
      {tabs.length > 1 && (
        <TabsList>
          {tabs.map(({ id, label, invalid = false, disabled }) => (
            <TabsTrigger key={id} value={id} disabled={disabled} invalid={invalid || invalidGroups.has(id)}>{label}</TabsTrigger>
          ))}
        </TabsList>
      )}
      {tabs.map(({ id, disabled = false, content }) => (
        <TabsContent key={id} value={id} forceMount className={cn('data-[state=inactive]:hidden', tabs.length > 1 && 'mt-7')}>
          <OpenTabContext value={setChosen}>
            <SettingsSaveGroup name={id}>{!disabled && content}</SettingsSaveGroup>
          </OpenTabContext>
        </TabsContent>
      ))}
    </Tabs>
  );
}
