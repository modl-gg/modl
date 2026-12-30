import type { ReactNode } from 'react';

interface ProfileSectionProps {
  readonly title: string;
  readonly empty?: string | null;
  readonly children: ReactNode;
}

export function ProfileSection({ title, empty = null, children }: ProfileSectionProps) {
  return (
    <section className="space-y-1">
      <h3 className="border-b pb-2 text-sm font-semibold">{title}</h3>
      {empty === null ? children : <p className="py-2 text-sm text-muted-foreground">{empty}</p>}
    </section>
  );
}
