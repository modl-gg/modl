import { Link } from 'wouter';
import { usePermissions } from '@/app/session/use-permissions';
import { useDropChangesWaitingFor } from '@/features/settings/save/SettingsSaveScope';
import { settingsPagePath, type SettingsPageId } from '@/features/settings/settings-access';

interface SetupLinkProps {
  readonly page: SettingsPageId;
  readonly children: string;
}

export function SetupLink({ page, children }: SetupLinkProps) {
  const { isSuperAdmin } = usePermissions();
  const dropWaitingChanges = useDropChangesWaitingFor(page);
  return isSuperAdmin ? <Link href={settingsPagePath(page)} onClick={dropWaitingChanges} className="underline underline-offset-2 hover:text-foreground">{children}</Link> : children;
}
