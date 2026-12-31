import { useMemo, type ComponentProps, type JSX } from 'react';
import ReactMarkdown, { type Components, type ExtraProps } from 'react-markdown';
import { useTranslation } from 'react-i18next';
import { cn, safeExternalHref } from '@/lib/utils';
import { processMarkdownContent } from '@/features/markdown/ticket-markdown';
import { ExternalLink } from './ExternalLink';
import { linkAddresses } from './link-addresses';
import { plainText } from './plain-text';
import { AttachmentTile } from '@/features/attachment/AttachmentTile';
import { useAttachmentViewer } from '@/features/attachment/use-attachment-viewer';
import { useMediaTrustPolicy } from '@/features/media/use-media-upload';
import { isTrustedMediaUrl } from '@/features/media/evidence-utils';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { useDateFormat } from '@/lib/time/use-date-format';

interface MarkdownRendererProps {
  content: string;
  className?: string;
  playerStrong?: NonNullable<Components['strong']>;
}

export type MarkdownElementProps<Tag extends keyof JSX.IntrinsicElements> = ComponentProps<Tag> & ExtraProps;

function MarkdownAttachment({ url, name }: { url: string; name: string }) {
  const { targets, open, dialog } = useAttachmentViewer([{ url, name }]);
  return (
    <span className="not-prose my-2 block">
      {targets.map((target) => <AttachmentTile key={url} target={target} onOpen={open} />)}
      {dialog}
    </span>
  );
}

type LinkNode = NonNullable<MarkdownElementProps<'a'>['node']>;

function containsImage({ children }: LinkNode): boolean {
  return children.some((child) => child.type === 'element' && (child.tagName === 'img' || containsImage(child)));
}

function MarkdownLink({ href, children, node, ...props }: MarkdownElementProps<'a'>) {
  const mediaTrustPolicy = useMediaTrustPolicy();
  if (href !== undefined && isTrustedMediaUrl(href, mediaTrustPolicy)) {
    return <MarkdownAttachment url={href} name={plainText(children)} />;
  }
  const safe = safeExternalHref(href);
  const holdsImage = node !== undefined && containsImage(node);
  const label = holdsImage ? href : children;
  const link = safe?.startsWith('/') === true
    ? <a href={safe} {...props}>{label}</a>
    : <ExternalLink href={href}>{label}</ExternalLink>;
  return holdsImage ? <>{children}{link}</> : link;
}

function MarkdownImage({ src, alt }: MarkdownElementProps<'img'>) {
  return typeof src === 'string' && src !== '' ? <MarkdownAttachment url={src} name={alt ?? ''} /> : alt;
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

const markdownComponents: Components = {
  a: MarkdownLink,
  img: MarkdownImage,
  pre: MarkdownPre,
  code: MarkdownCode,
  blockquote: MarkdownBlockquote,
  ul: MarkdownUnorderedList,
  ol: MarkdownOrderedList,
};

const MarkdownRenderer = ({ content, className, playerStrong }: MarkdownRendererProps) => {
  const { t } = useTranslation();
  const unknownTimeLabel = t('markdown.unknownTime');
  const markPlayers = playerStrong !== undefined;

  const dateFormat = useDateFormat();

  const processedContent = useMemo(
    () => processMarkdownContent(content, markPlayers, {
      unknown: unknownTimeLabel,
      format: (date) => formatDateWithTime(date, dateFormat),
    }),
    [content, markPlayers, unknownTimeLabel, dateFormat]
  );

  if (content === '') {
    return <div className={className}></div>;
  }

  return (
    <div className={cn(
      "prose prose-sm max-w-none wrap-anywhere",
      "prose-headings:text-foreground prose-p:text-foreground prose-strong:text-foreground",
      "prose-blockquote:text-muted-foreground prose-blockquote:border-l-border",
      "prose-ul:text-foreground prose-ol:text-foreground prose-li:text-foreground",
      "prose-a:text-primary prose-a:no-underline prose-a:hover:underline",
      "prose-hr:border-border",
      className
    )}>
      <ReactMarkdown
        skipHtml
        remarkPlugins={[linkAddresses]}
        components={playerStrong === undefined ? markdownComponents : { ...markdownComponents, strong: playerStrong }}
      >
        {processedContent}
      </ReactMarkdown>
    </div>
  );
};

export default MarkdownRenderer;
