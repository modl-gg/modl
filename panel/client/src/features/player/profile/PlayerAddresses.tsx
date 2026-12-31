import { useTranslation } from 'react-i18next';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { keyByContent } from '@/lib/stable-keys';
import { ProfileSection } from './ProfileSection';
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

function AddressRow({ address }: { readonly address: PlayerAddressRecord }) {
  const { t } = useTranslation();
  return (
    <li className="space-y-1 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-medium">{locationOf(address) ?? t('player.addresses.locationUnknown')}</span>
        {address.vpnStatus !== 'unknown' && (
          <StatusBadge intent={VPN_STATUS_INTENTS[address.vpnStatus]}>
            {t('player.addresses.vpn', { status: t(VPN_STATUS_LABELS[address.vpnStatus]) })}
          </StatusBadge>
        )}
        {address.hosting && <StatusBadge intent="warning">{t('player.addresses.hosting')}</StatusBadge>}
      </div>
      {address.asn !== undefined && address.asn !== '' && <p className="text-xs text-muted-foreground">{address.asn}</p>}
      <p className="text-xs text-muted-foreground">
        {t('player.addresses.seen', {
          first: formatDateWithTime(address.firstLogin),
          last: formatDateWithTime(address.lastLogin || address.firstLogin),
          logins: address.loginCount,
        })}
      </p>
    </li>
  );
}

export function PlayerAddresses({ addresses }: { readonly addresses: readonly PlayerAddressRecord[] }) {
  const { t } = useTranslation();
  return (
    <ProfileSection title={t('player.addresses.title')} empty={addresses.length === 0 ? t('player.addresses.none') : null}>
      <ul className="space-y-5">
        {keyByContent(addresses, (address) => `${address.firstLogin}:${address.lastLogin}:${address.asn ?? ''}`).map(({ key, item }) => (
          <AddressRow key={key} address={item} />
        ))}
      </ul>
    </ProfileSection>
  );
}
