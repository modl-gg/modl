import { createContext, use, useMemo, type ComponentProps, type JSX, type ReactNode } from 'react';
import ReactMarkdown, { type Components, type ExtraProps } from 'react-markdown';
import { useTranslation } from 'react-i18next';
import { cn } from '@/lib/utils';
import { processMarkdownContent } from '@/lib/ticket-markdown';
import { ClickablePlayer } from './clickable-player';
import { useMediaTrustPolicy } from '@/hooks/use-media-upload';
import { getTrustedEvidenceMediaType, type MediaTrustPolicy } from '@/utils/evidence-utils';
import { formatDateWithTime } from '@/utils/date-utils';
import { useDateFormat } from '@/hooks/use-date-format';

interface MarkdownRendererProps {
  content: string;
  className?: string;
  disableClickablePlayers?: boolean;
}

const PLAYER_MARKER_LABEL = /^\[PLAYER:(.*)\]$/;

function plainText(node: ReactNode): string {
  if (typeof node === 'string') return node;
  if (typeof node === 'number') return String(node);
  if (Array.isArray(node)) return node.map((child: ReactNode) => plainText(child)).join('');
  return '';
}

function PlayerName({ username, bold = false }: { username: string; bold?: boolean }) {
  const className = 'text-primary cursor-pointer hover:underline';
  return (
    <ClickablePlayer playerText={username} variant="text">
      {bold ? <strong className={className}>{username}</strong> : <span className={className}>{username}</span>}
    </ClickablePlayer>
  );
}

const MediaTrustPolicyContext = createContext<MediaTrustPolicy | null>(null);

function useTrustedMediaKind(href: string | undefined): 'image' | 'video' | null {
  const mediaTrustPolicy = use(MediaTrustPolicyContext);
  if (!href || mediaTrustPolicy === null) return null;
  const mediaType = getTrustedEvidenceMediaType(href, mediaTrustPolicy);
  return mediaType === 'image' || mediaType === 'video' ? mediaType : null;
}

type MarkdownElementProps<Tag extends keyof JSX.IntrinsicElements> = ComponentProps<Tag> & ExtraProps;

function PlayerAwareStrong({ children, node: _node, ...props }: MarkdownElementProps<'strong'>) {
  const playerMatch = PLAYER_MARKER_LABEL.exec(plainText(children));
  if (playerMatch) {
    return <PlayerName username={playerMatch[1] ?? ''} bold />;
  }
  return <strong {...props}>{children}</strong>;
}

function MediaFooterLink({ href, children }: { href: string | undefined; children: ReactNode }) {
  return (
    <div className="text-xs text-muted-foreground mt-1">
      <a href={href} target="_blank" rel="noopener noreferrer" className="text-primary hover:underline">
        {children}
      </a>
    </div>
  );
}

function MarkdownLink({ href, children, node: _node, ...props }: MarkdownElementProps<'a'>) {
  const { t } = useTranslation();
  const mediaKind = useTrustedMediaKind(href);

  switch (mediaKind) {
    case 'image':
      return (
        <div className="my-4">
          <img
            src={href}
            alt={plainText(children) || t('markdown.media')}
            className="max-w-full h-auto rounded border"
            style={{ maxWidth: '500px' }}
          />
          <MediaFooterLink href={href}>{t('markdown.viewFullSize')}</MediaFooterLink>
        </div>
      );
    case 'video':
      return (
        <div className="my-4">
          <video src={href} controls className="max-w-full h-auto rounded border" style={{ maxWidth: '500px' }} />
          <MediaFooterLink href={href}>{t('markdown.openInNewTab')}</MediaFooterLink>
        </div>
      );
    case null: {
      const isExternal = href?.startsWith('http') === true;
      return (
        <a
          href={href}
          target={isExternal ? '_blank' : undefined}
          rel={isExternal ? 'noopener noreferrer' : undefined}
          {...props}
        >
          {children}
        </a>
      );
    }
  }
}

function MarkdownImage({ src, alt, node: _node, ...props }: MarkdownElementProps<'img'>) {
  const source = typeof src === 'string' ? src : undefined;
  const mediaKind = useTrustedMediaKind(source);

  if (mediaKind === 'image') {
    return (
      <img
        src={source}
        alt={alt ?? ''}
        className="max-w-full h-auto rounded border"
        style={{ maxWidth: '500px' }}
        {...props}
      />
    );
  }

  return (
    <a href={source} target="_blank" rel="noopener noreferrer">
      {alt || source}
    </a>
  );
}

function MarkdownPre({ children, node: _node, ...props }: MarkdownElementProps<'pre'>) {
  return (
    <pre
      className="overflow-x-auto rounded border border-border bg-muted p-3 text-foreground [&_code]:rounded-none [&_code]:bg-transparent [&_code]:p-0"
      {...props}
    >
      {children}
    </pre>
  );
}

function MarkdownCode({ className, children, node: _node, ...props }: MarkdownElementProps<'code'>) {
  return (
    <code className={cn('rounded bg-muted px-1 py-0.5 font-mono text-sm text-foreground', className)} {...props}>
      {children}
    </code>
  );
}

function MarkdownBlockquote({ children, node: _node, ...props }: MarkdownElementProps<'blockquote'>) {
  return (
    <blockquote className="border-l-4 border-border pl-4 py-2 bg-muted/30 rounded-r" {...props}>
      {children}
    </blockquote>
  );
}

function MarkdownUnorderedList({ children, node: _node, ...props }: MarkdownElementProps<'ul'>) {
  return (
    <ul className="list-disc list-inside space-y-1" {...props}>
      {children}
    </ul>
  );
}

function MarkdownOrderedList({ children, node: _node, ...props }: MarkdownElementProps<'ol'>) {
  return (
    <ol className="list-decimal list-inside space-y-1" {...props}>
      {children}
    </ol>
  );
}

const plainMarkdownComponents: Components = {
  a: MarkdownLink,
  img: MarkdownImage,
  pre: MarkdownPre,
  code: MarkdownCode,
  blockquote: MarkdownBlockquote,
  ul: MarkdownUnorderedList,
  ol: MarkdownOrderedList,
};

const playerAwareMarkdownComponents: Components = {
  ...plainMarkdownComponents,
  strong: PlayerAwareStrong,
};

const MarkdownRenderer = ({ content, className, disableClickablePlayers = false }: MarkdownRendererProps) => {
  const { t } = useTranslation();
  const mediaTrustPolicy = useMediaTrustPolicy();
  const unknownTimeLabel = t('markdown.unknownTime');

  const dateFormat = useDateFormat();

  const processedContent = useMemo(
    () => processMarkdownContent(content, disableClickablePlayers, {
      unknown: unknownTimeLabel,
      format: (date) => formatDateWithTime(date, dateFormat),
    }),
    [content, disableClickablePlayers, unknownTimeLabel, dateFormat]
  );

  if (content === '') {
    return <div className={className}></div>;
  }

  return (
    <div className={cn(
      "prose prose-sm max-w-none",
      "prose-headings:text-foreground prose-p:text-foreground prose-strong:text-foreground",
      "prose-blockquote:text-muted-foreground prose-blockquote:border-l-border",
      "prose-ul:text-foreground prose-ol:text-foreground prose-li:text-foreground",
      "prose-a:text-primary prose-a:no-underline prose-a:hover:underline",
      "prose-hr:border-border",
      className
    )}>
      <MediaTrustPolicyContext value={mediaTrustPolicy}>
        <ReactMarkdown
          skipHtml
          components={disableClickablePlayers ? plainMarkdownComponents : playerAwareMarkdownComponents}
        >
          {processedContent}
        </ReactMarkdown>
      </MediaTrustPolicyContext>
    </div>
  );
};

export default MarkdownRenderer;
