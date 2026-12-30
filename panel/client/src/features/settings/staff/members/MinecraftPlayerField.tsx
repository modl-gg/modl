import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { X } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { PlayerHead } from '@/features/player/PlayerHead';
import { PlayerSearchFailure } from '@/features/player/PlayerSearchFailure';
import { usePlayerSearch, type PlayerSearch } from '@/features/player/players';
import { useOutsideInteraction } from '@/lib/browser/use-outside-interaction';
import type { AssignedPlayer } from './member-edit';

export function isOpenPlayerSearch(target: EventTarget | null): boolean {
  return target instanceof Element && target.closest('[data-player-search="open"]') !== null;
}

function PlayerName({ uuid, username }: AssignedPlayer) {
  return (
    <span className="flex min-w-0 items-center gap-3">
      <PlayerHead uuid={uuid} />
      <span className="min-w-0 truncate">{username}</span>
    </span>
  );
}

interface PlayerResultsProps {
  search: Exclude<PlayerSearch, { state: 'inactive' }>;
  query: string;
  isTaken: (uuid: string) => boolean;
  onPick: (player: AssignedPlayer) => void;
}

function PlayerResults({ search, query, isTaken, onPick }: PlayerResultsProps) {
  const { t } = useTranslation();
  if (search.state === 'pending') return <div className="flex justify-center py-4"><LoadingSpinner className="h-5 w-5 text-muted-foreground" /></div>;
  if (search.state === 'failed') return <PlayerSearchFailure onRetry={search.retry} />;

  const available = search.players.filter(({ uuid }) => !isTaken(uuid));
  if (available.length === 0) {
    return (
      <p className="px-2 py-3 text-label text-muted-foreground">
        {search.players.length > 0 ? t('settings.staff.allPlayersAssigned') : t('settings.staff.noPlayersFound', { query })}
      </p>
    );
  }
  return available.map(({ uuid, username }) => (
    <button
      key={uuid}
      type="button"
      className="flex w-full items-center justify-between gap-3 rounded-md px-2 py-2 text-left text-sm hover:bg-muted focus-visible:bg-muted focus-visible:outline-hidden"
      onClick={() => { onPick({ uuid, username: username || uuid }); }}
    >
      <PlayerName uuid={uuid} username={username || uuid} />
      {username !== '' && available.some((other) => other.uuid !== uuid && other.username === username) && (
        <span className="shrink-0 font-mono text-xs text-muted-foreground">{uuid.slice(0, 8)}</span>
      )}
    </button>
  ));
}

function PlayerSearchField({ isTaken, onPick }: Pick<PlayerResultsProps, 'isTaken' | 'onPick'>) {
  const { t } = useTranslation();
  const searchId = useId();
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState(false);
  const search = usePlayerSearch(query);
  const inside = useOutsideInteraction(() => { setOpen(false); });
  const showsResults = open && search.state !== 'inactive';

  return (
    <div
      className="relative space-y-2"
      data-player-search={showsResults ? 'open' : 'closed'}
      onKeyDown={(event) => { if (event.key === 'Escape') setOpen(false); }}
      {...inside}
    >
      <Label htmlFor={searchId}>{t('settings.minecraftAccount.title')}</Label>
      <Input
        id={searchId}
        type="search"
        autoComplete="off"
        placeholder={t('settings.staff.searchByUsernameOrUuid')}
        value={query}
        onFocus={() => { setOpen(true); }}
        onChange={(event) => {
          setQuery(event.target.value);
          setOpen(true);
        }}
      />
      {showsResults && (
        <div className="absolute inset-x-0 top-full z-10 mt-1 max-h-56 overflow-y-auto rounded-md bg-popover p-1 text-popover-foreground shadow-lg">
          <PlayerResults search={search} query={query} isTaken={isTaken} onPick={onPick} />
        </div>
      )}
    </div>
  );
}

interface MinecraftPlayerFieldProps {
  player: AssignedPlayer | null;
  isTaken: (uuid: string) => boolean;
  onChange: (player: AssignedPlayer | null) => void;
}

export function MinecraftPlayerField({ player, isTaken, onChange }: MinecraftPlayerFieldProps) {
  const { t } = useTranslation();
  if (player === null) return <PlayerSearchField isTaken={isTaken} onPick={onChange} />;
  return (
    <div className="space-y-2">
      <p className="text-label font-medium">{t('settings.minecraftAccount.title')}</p>
      <div className="flex min-h-10 items-center justify-between gap-3 text-sm">
        <PlayerName {...player} />
        <IconAction variant="secondary" icon={X} label={t('settings.staff.clearAssignment')} onClick={() => { onChange(null); }} />
      </div>
    </div>
  );
}
