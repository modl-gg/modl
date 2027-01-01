import type { PanelTicketReply } from '@/features/ticket/tickets';
import { hasVisibleText } from '@/lib/visible-text.ts';
import type { ReplyChoice } from '../messages/quick-actions';
import type { ReduceDuration } from './ReduceDurationFields';

export interface ReplyDraft {
  readonly text: string;
  readonly template: string;
  readonly choice: ReplyChoice;
  readonly reduceDuration: ReduceDuration;
  readonly files: readonly File[];
}

export interface ReplyState {
  readonly draft: ReplyDraft;
  readonly unansweredId: string | undefined;
}

type StoredReply = Pick<PanelTicketReply, 'id' | 'content' | 'attachments'>;

export const INITIAL_REPLY_DRAFT: ReplyDraft = {
  text: '',
  template: '',
  choice: { kind: 'comment' },
  reduceDuration: { value: 0, unit: 'days' },
  files: [],
};

export const INITIAL_REPLY_STATE: ReplyState = { draft: INITIAL_REPLY_DRAFT, unansweredId: undefined };

export function hasReply({ text, files }: Pick<ReplyDraft, 'text' | 'files'>): boolean {
  return hasVisibleText(text) || files.length > 0;
}

export function afterSuccess(state: ReplyState, sent: ReplyDraft): ReplyState {
  return { draft: state.draft === sent ? INITIAL_REPLY_DRAFT : state.draft, unansweredId: undefined };
}

export function afterFailure({ draft }: ReplyState, sent: ReplyDraft, id: string): ReplyState {
  if (draft === sent || draft === INITIAL_REPLY_DRAFT) return { draft: sent, unansweredId: id };
  return {
    draft: {
      ...draft,
      text: [sent.text, draft.text].filter((text) => text !== '').join('\n\n'),
      files: [...sent.files, ...draft.files],
    },
    unansweredId: id,
  };
}

const BLANK_LINE = /^[^\S\n]*\n\s*\n\s*/;

function textAfter(text: string, stored: string): string {
  const typed = text.trim();
  if (!typed.startsWith(stored)) return text;
  const rest = typed.slice(stored.length);
  return rest === '' || BLANK_LINE.test(rest) ? rest.trimStart() : text;
}

function filesAfter(files: readonly File[], storedNames: readonly (string | undefined)[]): readonly File[] {
  return storedNames.reduce<readonly File[]>((left, storedName) => {
    const index = left.findIndex(({ name }) => name === storedName);
    return index < 0 ? left : left.toSpliced(index, 1);
  }, files);
}

export function afterArrival(state: ReplyState, messages: readonly StoredReply[]): ReplyState {
  const { draft, unansweredId } = state;
  const stored = unansweredId === undefined ? undefined : messages.find(({ id }) => id === unansweredId);
  if (stored === undefined) return state;

  const text = textAfter(draft.text, stored.content);
  const files = filesAfter(draft.files, stored.attachments.map(({ fileName }) => fileName));
  return text === '' && files.length === 0 ? INITIAL_REPLY_STATE : { draft: { ...draft, text, files }, unansweredId: undefined };
}
