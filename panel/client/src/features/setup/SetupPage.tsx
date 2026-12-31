import { useRef } from 'react';
import { Redirect, useParams } from 'wouter';
import { useAuth } from '@/app/session/use-auth';
import { SUPER_ADMIN_ROLE } from '@/app/session/permissions';
import { PANEL_HOME_PATH } from '@/lib/navigation/return-path';
import { SetupAccess, SetupAccessLoading } from '@/features/setup/SetupAccess';
import { LastSetupScreenContext } from '@/features/setup/setup-slide';
import { SetupWizard } from '@/features/setup/SetupWizard';

function SetupScreens() {
  const { user, isLoading } = useAuth();
  const { step } = useParams<{ step?: string }>();

  if (isLoading) return <SetupAccessLoading />;
  if (!user) return <SetupAccess />;
  if (user.role !== SUPER_ADMIN_ROLE) return <Redirect to={PANEL_HOME_PATH} />;
  return <SetupWizard requested={step} />;
}

const SetupPage = () => {
  const lastScreenRef = useRef<number | null>(null);
  return (
    <LastSetupScreenContext value={lastScreenRef}>
      <SetupScreens />
    </LastSetupScreenContext>
  );
};

export default SetupPage;
