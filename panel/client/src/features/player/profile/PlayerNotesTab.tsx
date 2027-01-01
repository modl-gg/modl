import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PlayerNoteKind } from '@proto/modl/v1/player_pb.ts';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Textarea } from '@/components/ui/Textarea';
import { ProfileEmpty } from './ProfileEmpty';
import { hasVisibleText } from '@/lib/visible-text';
import { keyByContent } from '@/lib/stable-keys';
import { useAddPlayerNote } from '@/features/player/players';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { LoadOnScroll } from '@/components/ui/LoadOnScroll';
import { refusalText } from '@/api/refusal-messages';
import type { LaterRecords } from '@/features/player/later-records';
import type { PlayerNoteRecord } from './player-profile';

function AddPlayerNoteForm({ playerId, onClose }: { readonly playerId: string; readonly onClose: () => void }) {
  const { t } = useTranslation();
  const [text, setText] = useState('');
  const addNote = useAddPlayerNote();

  const submit = () => {
    addNote.mutate({ uuid: playerId, text: text.trim() }, {
      onSuccess: () => {
        toast({ title: t('player.noteAdded') });
        onClose();
      },
      onError: (error) => {
        toast({ title: t('player.addNoteFailed'), description: refusalText(error, t, t('common.unknownError')), variant: 'destructive' });
      },
    });
  };

  return (
    <div className="space-y-2">
      <Textarea
        className="h-20"
        aria-label={t('player.addNote')}
        placeholder={t('player.notePlaceholder')}
        value={text}
        onChange={(event) => setText(event.target.value)}
      />
      <div className="flex justify-end gap-2">
        <Button size="sm" variant="secondary" onClick={onClose}>
          {t('common.cancel')}
        </Button>
        <Button size="sm" disabled={!hasVisibleText(text) || addNote.isPending} onClick={submit}>
          {t('player.saveNote')}
        </Button>
      </div>
    </div>
  );
}

interface PlayerNotesTabProps {
  readonly playerId: string;
  readonly notes: readonly PlayerNoteRecord[];
  readonly later: LaterRecords<PlayerNoteRecord>;
}

export function PlayerNotesTab({ playerId, notes, later }: PlayerNotesTabProps) {
  const { t } = useTranslation();
  const [isAdding, setIsAdding] = useState(false);
  const { canAddPlayerNotes } = usePermissions();

  return (
    <>
      {isAdding && canAddPlayerNotes && <AddPlayerNoteForm playerId={playerId} onClose={() => setIsAdding(false)} />}
      {!isAdding && canAddPlayerNotes && (
        <Button size="sm" variant="secondary" onClick={() => setIsAdding(true)}>
          {t('player.addNote')}
        </Button>
      )}
      {notes.length > 0 ? (
        <ul className="divide-y">
          {keyByContent(notes, (note) => note.id || `${note.date}:${note.text}`).map(({ key, item: note }) => (
            <li key={key} className="py-2 text-sm">
              <div>
                <p>
                  {note.kind === PlayerNoteKind.WARNING && (
                    <Badge variant="destructive" className="mr-2">{t('player.noteWarningBadge')}</Badge>
                  )}
                  {note.text}
                </p>
                <p className="text-xs text-muted-foreground">
                  {t('evidence.issuedBy', {
                    issuer: note.issuerName || t('common.unknown'),
                    date: note.date === '' ? t('common.unknown') : formatDateWithTime(note.date),
                  })}
                </p>
              </div>
            </li>
          ))}
        </ul>
      ) : (
        !isAdding && <ProfileEmpty>{t('player.noStaffNotes')}</ProfileEmpty>
      )}
      {later.hasMore && (
        <LoadOnScroll
          loading={later.loading}
          failure={later.error === null ? null : refusalText(later.error, t, t('common.unknownError'))}
          onLoad={later.load}
        />
      )}
    </>
  );
}
