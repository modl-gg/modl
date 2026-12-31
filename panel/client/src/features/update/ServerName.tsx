import { useTranslation } from 'react-i18next';
import type { ServerUpdate } from '@/features/update/server-updates';
import { serverDetails, serverLabel } from './server-label';

export function ServerName({ server }: { server: ServerUpdate }) {
  const { t } = useTranslation();
  const details = serverDetails(server, t);
  return (
    <span className="min-w-0 break-words">
      <span className="font-medium">{serverLabel(server, t)}</span>
      {details !== '' && <span className="ml-2 text-muted-foreground">{details}</span>}
    </span>
  );
}
