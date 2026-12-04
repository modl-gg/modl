export type AnnouncementVariant = 'info' | 'success' | 'warning' | 'error';

type AnnouncementRole = 'alert' | 'status';

const announcementRoles: Record<AnnouncementVariant, AnnouncementRole> = {
  info: 'status',
  success: 'status',
  warning: 'status',
  error: 'alert',
};

export function announcementRole(variant: AnnouncementVariant, announce: boolean): AnnouncementRole | undefined {
  return announce ? announcementRoles[variant] : undefined;
}
