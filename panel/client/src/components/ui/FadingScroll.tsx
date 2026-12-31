import { useCallback, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

const MAX_FADE_PX = 64;
const TOP_FADE_VARIABLE = '--scroll-fade-top';
const BOTTOM_FADE_VARIABLE = '--scroll-fade-bottom';

function fadeOver(hiddenPx: number): string {
  return `${Math.max(0, Math.min(hiddenPx, MAX_FADE_PX))}px`;
}

function updateFade(element: HTMLElement): void {
  const below = element.scrollHeight - element.clientHeight - element.scrollTop;
  element.style.setProperty(TOP_FADE_VARIABLE, fadeOver(element.scrollTop));
  element.style.setProperty(BOTTOM_FADE_VARIABLE, fadeOver(below));
}

export function FadingScroll({ className, children }: { className?: string | undefined; children: ReactNode }) {
  const attach = useCallback((element: HTMLDivElement | null) => {
    if (element === null) return undefined;
    const update = () => { updateFade(element); };
    const observer = new ResizeObserver(update);
    observer.observe(element);
    for (const content of element.children) observer.observe(content);
    element.addEventListener('scroll', update, { passive: true });
    return () => {
      observer.disconnect();
      element.removeEventListener('scroll', update);
    };
  }, []);

  return (
    <div ref={attach} className={cn('scroll-py-16 overflow-y-auto mask-t-from-[calc(100%-var(--scroll-fade-top,0px))] mask-b-from-[calc(100%-var(--scroll-fade-bottom,0px))]', className)}>
      <div>{children}</div>
    </div>
  );
}
