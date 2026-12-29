import type { SetupEnvironment } from '@/features/setup/setup';

export interface SetupStepProps {
  environment: SetupEnvironment;
  done: boolean;
}
