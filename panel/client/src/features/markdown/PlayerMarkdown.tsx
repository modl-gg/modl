import { ClickablePlayer } from '@/features/player/ClickablePlayer';
import MarkdownRenderer, { type MarkdownElementProps } from './MarkdownRenderer';
import { plainText } from './plain-text';

const PLAYER_MARKER_LABEL = /^\[PLAYER:(.*)\]$/;

function PlayerStrong({ children, node: _node, ...props }: MarkdownElementProps<'strong'>) {
  const username = PLAYER_MARKER_LABEL.exec(plainText(children))?.[1];
  if (username === undefined) {
    return <strong {...props}>{children}</strong>;
  }
  return (
    <ClickablePlayer playerText={username} variant="text">
      <strong className="text-primary cursor-pointer hover:underline">{username}</strong>
    </ClickablePlayer>
  );
}

interface PlayerMarkdownProps {
  readonly content: string;
  readonly className?: string;
}

export function PlayerMarkdown(props: PlayerMarkdownProps) {
  return <MarkdownRenderer {...props} playerStrong={PlayerStrong} />;
}
