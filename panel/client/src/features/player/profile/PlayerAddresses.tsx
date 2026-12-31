import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ListColumns, ListRow } from '@/components/ui/List';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { keyByContent } from '@/lib/stable-keys';
import { ProfileList } from './ProfileList';
import type { VpnStatusId } from '@/features/player/players';
import { formatDateWithTime } from '@/lib/time/date-utils';
import type { PlayerAddressRecord } from './player-profile';

type KnownVpnStatus = Exclude<VpnStatusId, 'unknown'>;

const VPN_STATUS_LABELS: Record<KnownVpnStatus, string> = {
  yes: 'player.addresses.vpnYes',
  no: 'player.addresses.vpnNo',
};

const VPN_STATUS_INTENTS: Record<KnownVpnStatus, 'destructive' | 'neutral'> = {
  yes: 'destructive',
  no: 'neutral',
};

function locationOf(address: PlayerAddressRecord): string | null {
  const parts = [address.region, address.country].filter((part): part is string => part !== undefined && part !== '');
  return parts.length === 0 ? null : parts.join(', ');
}

function AddressColumns({ children }: { readonly children: ReactNode }) {
  return <ListColumns className="max-sm:hidden sm:*:w-36 sm:*:last:w-16 xl:*:w-36">{children}</ListColumns>;
}

function AddressRow({ address }: { readonly address: PlayerAddressRecord }) {
  const { t } = useTranslation();
  const first = formatDateWithTime(address.firstLogin);
  const last = formatDateWithTime(address.lastLogin || address.firstLogin);
  return (
    <ListRow
      title={(
        <span className="flex flex-wrap items-center gap-x-2">
          {locationOf(address) ?? t('player.addresses.locationUnknown')}
          {address.vpnStatus !== 'unknown' && (
            <StatusBadge intent={VPN_STATUS_INTENTS[address.vpnStatus]}>
              {t('player.addresses.vpn', { status: t(VPN_STATUS_LABELS[address.vpnStatus]) })}
            </StatusBadge>
          )}
          {address.hosting && <StatusBadge intent="warning">{t('player.addresses.hosting')}</StatusBadge>}
          {address.crowded && <StatusBadge intent="neutral">{t('player.addresses.crowded')}</StatusBadge>}
        </span>
      )}
      description={(
        <span className="block text-xs">
          <span className="block">{address.asn}</span>
          <span className="block sm:hidden">{t('player.addresses.seen', { first, last, logins: address.loginCount })}</span>
        </span>
      )}
      column={(
        <AddressColumns>
          <span className="text-xs">{first}</span>
          <span className="text-xs">{last}</span>
          <span className="text-xs">{address.loginCount}</span>
        </AddressColumns>
      )}
    />
  );
}

export function PlayerAddresses({ addresses }: { readonly addresses: readonly PlayerAddressRecord[] }) {
  const { t } = useTranslation();
  return (
    <ProfileList
      title={t('player.addresses.title')}
      count={addresses.length}
      empty={t('player.addresses.none')}
      column={(
        <AddressColumns>
          <span>{t('player.addresses.firstSeen')}</span>
          <span>{t('player.addresses.lastSeen')}</span>
          <span>{t('player.addresses.logins')}</span>
        </AddressColumns>
      )}
    >
      {keyByContent(addresses, (address) => `${address.firstLogin}:${address.lastLogin}:${address.asn ?? ''}`).map(({ key, item }) => (
        <AddressRow key={key} address={item} />
      ))}
    </ProfileList>
  );
}
