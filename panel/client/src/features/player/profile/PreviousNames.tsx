import { useTranslation } from 'react-i18next';
import { keyByContent } from '@/lib/stable-keys';
import { ProfileSection } from './ProfileSection';
import type { PlayerUsernameRecord } from './player-profile';

export function PreviousNames({ names }: { readonly names: readonly PlayerUsernameRecord[] }) {
  const { t } = useTranslation();
  return (
    <ProfileSection title={t('player.previousNames')} empty={names.length === 0 ? t('player.noPreviousNames') : null}>
      <ul className="divide-y">
        {keyByContent(names, (name) => `${name.username}:${name.date}`).map(({ key, item: name }) => (
          <li key={key} className="py-2 text-sm">{name.username}</li>
        ))}
      </ul>
    </ProfileSection>
  );
}
