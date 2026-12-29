import { AddressForwardingBanner } from '@/features/settings/moderation/player-addresses/ForwardingNoticeBanner';
import { LookupChoiceBanner } from '@/features/settings/moderation/player-addresses/LookupChoiceBanner';
import { UpdateBanner } from '@/features/update/UpdateBanner';
import { PAGE_GUTTER_X } from '@/components/ui/page-gutter';

export function PanelNotices() {
  return (
    <div className={`space-y-2 pt-4 empty:hidden ${PAGE_GUTTER_X}`}>
      <UpdateBanner />
      <AddressForwardingBanner />
      <LookupChoiceBanner />
    </div>
  );
}
