import { useTranslation } from 'react-i18next';
import { ListRow } from '@/components/ui/List';
import { keyByContent } from '@/lib/stable-keys';
import { ProfileList } from './ProfileList';
import type { PlayerUsernameRecord } from './player-profile';

export function PreviousNames({ names }: { readonly names: readonly PlayerUsernameRecord[] }) {
  const { t } = useTranslation();
  return (
    <ProfileList title={t('player.previousNames')} count={names.length} empty={t('player.noPreviousNames')}>
      {keyByContent(names, (name) => `${name.username}:${name.date}`).map(({ key, item: name }) => (
        <ListRow key={key} title={name.username} />
      ))}
    </ProfileList>
  );
}
