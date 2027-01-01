import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

interface SettingsTableProps {
  head?: ReactNode;
  className?: string | undefined;
  children: ReactNode;
}

export function SettingsTable({ head, className, children }: SettingsTableProps) {
  return (
    <div className="-mx-3 overflow-x-auto px-3">
      <table className={cn('w-full table-fixed text-sm', className)}>
        {head !== undefined && (
          <thead>
            <tr className="border-b text-left text-label *:pb-3 *:font-semibold">{head}</tr>
          </thead>
        )}
        <tbody className="divide-y *:h-13">{children}</tbody>
      </table>
    </div>
  );
}
