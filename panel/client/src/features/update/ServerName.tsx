import { useTranslation } from 'react-i18next';
import { platformLabel } from '@/features/update/platform-labels';
import type { ServerUpdate } from '@/features/update/server-updates';
import { serverLabel } from './server-label';

export function ServerName({ server }: { server: ServerUpdate }) {
  const { t } = useTranslation();
  const label = serverLabel(server, t);
  const platform = server.platform === '' ? '' : platformLabel(server.platform, t);
  const details = [platform === label ? '' : platform, server.pluginVersion].filter((detail) => detail !== '');
  return (
    <span className="min-w-0 break-words">
      <span className="font-medium">{label}</span>
      {details.length > 0 && <span className="ml-2 text-muted-foreground">{details.join(' · ')}</span>}
    </span>
  );
}
