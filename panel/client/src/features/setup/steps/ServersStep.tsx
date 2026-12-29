import AddServerDialog from '@/features/settings/general/minecraft-servers/AddServerDialog';
import ServersList from '@/features/settings/general/minecraft-servers/ServersList';

export function ServersStep() {
  return (
    <div className="space-y-3">
      <div className="flex justify-end">
        <AddServerDialog />
      </div>
      <ServersList />
    </div>
  );
}
