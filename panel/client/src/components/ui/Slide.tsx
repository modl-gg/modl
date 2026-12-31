import { useEffectEvent, useLayoutEffect, useRef, type ReactNode, type RefObject } from 'react';
import { prefersReducedMotion } from '@/lib/browser/reduced-motion';
import { directionBetween, type SlideDirection } from '@/lib/navigation/page-moves';

const ENTERS_FROM: Readonly<Record<SlideDirection, string>> = { forward: '4rem', back: '-4rem' };
const TIMING: KeyframeAnimationOptions = { duration: 280, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' };

interface SlideProps {
  view: string;
  directionOf: () => SlideDirection | null;
  className?: string | undefined;
  children: ReactNode;
}

export function Slide({ view, directionOf, className, children }: SlideProps) {
  const ref = useRef<HTMLDivElement>(null);
  const enter = useEffectEvent(() => {
    const direction = directionOf();
    if (direction === null || prefersReducedMotion()) return;
    ref.current?.animate([{ opacity: 0, transform: `translateX(${ENTERS_FROM[direction]})` }, { opacity: 1, transform: 'none' }], TIMING);
  });

  useLayoutEffect(() => {
    enter();
  }, [view]);

  return <div ref={ref} className={className}>{children}</div>;
}

export type LastStepRef = RefObject<number | null>;

interface StepSlideProps {
  step: number;
  lastStepRef?: LastStepRef | null;
  className?: string;
  children: ReactNode;
}

export function StepSlide({ step, lastStepRef, className, children }: StepSlideProps) {
  const ownStepRef = useRef<number | null>(null);
  const shownRef = lastStepRef ?? ownStepRef;
  const directionOf = () => {
    const direction = directionBetween(shownRef.current, step);
    shownRef.current = step;
    return direction;
  };
  return <Slide view={String(step)} directionOf={directionOf} className={className}>{children}</Slide>;
}
