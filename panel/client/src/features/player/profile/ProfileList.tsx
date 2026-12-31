import type { ReactNode } from 'react';
import { ListGroup, ListRows } from '@/components/ui/List';

interface ProfileListProps {
  readonly title: string;
  readonly count: number;
  readonly empty: string;
  readonly column?: ReactNode;
  readonly notice?: ReactNode;
  readonly children: ReactNode;
}

export function ProfileList({ title, count, empty, column, notice, children }: ProfileListProps) {
  return (
    <ListGroup title={title} count={count} column={count === 0 ? undefined : column}>
      {notice}
      {count === 0 ? <p className="py-4 text-sm text-muted-foreground">{empty}</p> : <ListRows>{children}</ListRows>}
    </ListGroup>
  );
}
