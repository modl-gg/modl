import { getAvatarUrl } from './avatars';

export function PlayerHead({ uuid }: { readonly uuid: string }) {
  return <img src={getAvatarUrl(uuid, 48)} alt="" className="h-6 w-6 shrink-0 rounded-sm bg-muted" />;
}
