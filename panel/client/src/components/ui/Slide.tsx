import { useEffectEvent, useLayoutEffect, useRef, useState, type ReactNode } from 'react';
import { useLocation } from 'wouter';
import { prefersReducedMotion } from '@/lib/browser/reduced-motion';
import { slideDirection, type PageDepth, type SlideDirection } from '@/lib/navigation/page-depth';
import { usePreviousPath } from '@/lib/navigation/page-trail';

const ENTERS_FROM: Readonly<Record<SlideDirection, string>> = { forward: '4rem', back: '-4rem' };
const TIMING: KeyframeAnimationOptions = { duration: 280, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' };

interface SlideProps {
  step: string;
  direction: SlideDirection | null;
  className?: string | undefined;
  children: ReactNode;
}

function Slide({ step, direction, className, children }: SlideProps) {
  const ref = useRef<HTMLDivElement>(null);
  const enter = useEffectEvent(() => {
    if (direction === null || prefersReducedMotion()) return;
    ref.current?.animate([{ opacity: 0, transform: `translateX(${ENTERS_FROM[direction]})` }, { opacity: 1, transform: 'none' }], TIMING);
  });

  useLayoutEffect(() => {
    enter();
  }, [step]);

  return <div ref={ref} className={className}>{children}</div>;
}

interface PageSlideProps {
  depthOf: PageDepth;
  className?: string;
  children: ReactNode;
}

export function PageSlide({ depthOf, className, children }: PageSlideProps) {
  const [path] = useLocation();
  const previous = usePreviousPath();
  const direction = previous === null ? null : slideDirection(depthOf(previous), depthOf(path));
  return <Slide step={path} direction={direction} className={className}>{children}</Slide>;
}

export function DepthSlide({ depth, className, children }: { depth: number; className?: string; children: ReactNode }) {
  const [shown, setShown] = useState<{ depth: number; direction: SlideDirection | null }>({ depth, direction: null });
  if (shown.depth !== depth) setShown({ depth, direction: slideDirection(shown.depth, depth) });
  return <Slide step={String(depth)} direction={shown.direction} className={className}>{children}</Slide>;
}
