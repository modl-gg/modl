import type { ReactNode } from 'react';
import { useLocation } from 'wouter';
import { Slide } from '@/components/ui/Slide';
import type { PageMoveRule } from '@/lib/navigation/page-moves';
import { usePageTrail } from './PageTrail';

interface PageSlideProps {
  rule?: PageMoveRule;
  className?: string;
  children: ReactNode;
}

export function PageSlide({ rule, className, children }: PageSlideProps) {
  const [path] = useLocation();
  const trail = usePageTrail();
  const directionOf = () => {
    if (trail.from === null) return null;
    return rule === undefined ? trail.direction : rule(trail.from, trail.path);
  };
  return <Slide view={path} directionOf={directionOf} className={className}>{children}</Slide>;
}
