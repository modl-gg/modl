import { useAccountSecurity } from '@/features/auth/sign-in';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { AuthenticatorRow } from './AuthenticatorRow';
import PasskeySettings from './PasskeySettings';
import { PasswordRow } from './PasswordRow';
import { SessionList } from './SessionList';

function CredentialSections() {
  const load = useAccountSecurity();
  const security = load.data;

  if (security === undefined) return <SettingsLoadPlaceholder loads={[load]} />;
  return (
    <>
      <div>
        <PasswordRow security={security} />
        <AuthenticatorRow security={security} />
      </div>
      <PasskeySettings security={security} />
    </>
  );
}

export default function SecuritySettings() {
  return (
    <div className="space-y-9">
      <CredentialSections />
      <SessionList />
    </div>
  );
}
