import { LookupChoice } from '@/features/settings/moderation/player-addresses/LookupChoice';
import { usePlayerAddressSettings } from '@/features/settings/moderation/player-addresses/player-addresses';
import { StepLoadState } from './StepLoadState';

export function PlayerAddressesStep() {
  const settings = usePlayerAddressSettings(true);

  if (settings.data === undefined) {
    return <StepLoadState isError={settings.isError} onRetry={() => { void settings.refetch(); }} />;
  }
  return <LookupChoice settings={settings.data} />;
}
