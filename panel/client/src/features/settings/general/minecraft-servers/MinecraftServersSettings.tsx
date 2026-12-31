import AddServerDialog from './AddServerDialog';
import ServersList from './ServersList';
import { SettingsPageAction } from '../../layout/SettingsPageFrame';

export default function MinecraftServersSettings() {
  return (
    <>
      <SettingsPageAction>
        <AddServerDialog />
      </SettingsPageAction>
      <ServersList />
    </>
  );
}
