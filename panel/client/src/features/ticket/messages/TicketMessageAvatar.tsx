import { memo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/app/session/use-auth';
import { getAvatarUrl } from '@/features/player/avatars';
import type { StaffMember } from '@/features/settings/staff/members/staff';
import { sameStaffName } from '../detail/staff-name-key';
import type { TicketMessageView } from '../ticket-view';
import type { TicketSenderType } from './ticket-reply-kind';

const AVATAR_SIZE = 32;

interface AvatarFallbackProps {
  initials: string;
  className: string;
  textClassName: string;
}

function AvatarFallback({ initials, className, textClassName }: AvatarFallbackProps) {
  return (
    <div className={`h-8 w-8 rounded-md flex items-center justify-center shrink-0 ${className}`}>
      <span className={`text-xs font-bold ${textClassName}`}>{initials}</span>
    </div>
  );
}

interface AvatarImageProps {
  src: string;
  alt: string;
  fallback: AvatarFallbackProps;
}

function AvatarImage({ src, alt, fallback }: AvatarImageProps) {
  const [failed, setFailed] = useState(false);

  if (failed) {
    return <AvatarFallback {...fallback} />;
  }

  return (
    <img
      src={src}
      alt={alt}
      decoding="sync"
      className="h-8 w-8 shrink-0 rounded-md bg-muted object-cover text-transparent"
      onError={() => {
        setFailed(true);
      }}
    />
  );
}

type AvatarRole = 'user' | 'staff' | 'system';

function avatarRoleOf(senderType: TicketSenderType, staff: boolean): AvatarRole {
  if (senderType === 'user') return 'user';
  if (senderType === 'staff' || staff) return 'staff';
  return 'system';
}

const PERSON_AVATAR_STYLES = {
  user: { initialsKey: 'ticket.initials.user', className: 'bg-primary/10', textClassName: 'text-primary' },
  staff: { initialsKey: 'ticket.initials.staff', className: 'bg-success/10', textClassName: 'text-success' },
} as const;

export interface TicketSenderAvatarProps {
  sender: string;
  senderType: TicketSenderType;
  staff: boolean;
  userAvatarUrl: string;
  staffAvatarUrl: string;
}

export function TicketSenderAvatar({ sender, senderType, staff, userAvatarUrl, staffAvatarUrl }: TicketSenderAvatarProps) {
  const { t } = useTranslation();
  const role = avatarRoleOf(senderType, staff);

  if (role === 'system') {
    return <AvatarFallback initials={t('ticket.initials.system')} className="bg-muted" textClassName="text-muted-foreground" />;
  }

  const style = PERSON_AVATAR_STYLES[role];
  const initials = sender.substring(0, 2) || t(style.initialsKey);
  const fallback = { initials, className: style.className, textClassName: style.textClassName };
  const avatarUrl = role === 'user' ? userAvatarUrl : staffAvatarUrl;
  return avatarUrl
    ? <AvatarImage key={avatarUrl} src={avatarUrl} alt={t('ticket.avatarAlt', { name: sender })} fallback={fallback} />
    : <AvatarFallback {...fallback} />;
}

interface TicketMessageAvatarProps {
  message: TicketMessageView;
  creatorUuid: string;
  staff: readonly StaffMember[] | undefined;
}

function staffAvatarUrlOf(message: TicketMessageView, staff: readonly StaffMember[] | undefined): string {
  if (message.avatar) return message.avatar;
  const minecraftUuid = staff?.find((member) => member.username === message.sender)?.assignedMinecraftUuid;
  return minecraftUuid ? getAvatarUrl(minecraftUuid, AVATAR_SIZE) : '';
}

function TicketMessageAvatarView({ message, creatorUuid, staff }: TicketMessageAvatarProps) {
  const { user } = useAuth();
  const ownUuid = user !== null && sameStaffName(message.sender, user.username) ? user.minecraftAccount?.uuid : undefined;
  return (
    <TicketSenderAvatar
      sender={message.sender}
      senderType={message.senderType}
      staff={message.staff}
      userAvatarUrl={creatorUuid ? getAvatarUrl(creatorUuid, AVATAR_SIZE) : ''}
      staffAvatarUrl={ownUuid === undefined ? staffAvatarUrlOf(message, staff) : getAvatarUrl(ownUuid, AVATAR_SIZE)}
    />
  );
}

export const TicketMessageAvatar = memo(TicketMessageAvatarView);
