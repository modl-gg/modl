import type { ReactNode } from 'react';

interface ProfileSectionProps {
  readonly title: string;
  readonly empty?: string | null;
  readonly children: ReactNode;
}

export function ProfileSection({ title, empty = null, children }: ProfileSectionProps) {
  return (
    <section className="space-y-3">
      <h3 className="text-base font-semibold">{title}</h3>
      {empty === null ? children : <p className="text-sm text-muted-foreground">{empty}</p>}
    </section>
  );
}
