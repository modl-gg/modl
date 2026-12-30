import { useId, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Input } from '@/components/ui/Input';
import { SelectTrigger, SelectValue } from '@/components/ui/Select';
import { PencilSolid } from '@/components/ui/solid-icons';
import { useOutsideInteraction } from '@/lib/browser/use-outside-interaction';
import type { WholeNumberRange } from '@/lib/whole-number';
import { cn } from '@/lib/utils';

const CELL_CLASSES = '-ml-3 h-10 w-full rounded-md px-3 hover:bg-field';

interface NumberCellInputProps {
  labelledBy: string;
  range: WholeNumberRange;
  value: string;
  invalid?: boolean;
  className?: string;
  onChange: (value: string) => void;
}

export function NumberCellInput({ labelledBy, range, value, invalid = false, className, onChange }: NumberCellInputProps) {
  return (
    <Input
      autoFocus
      type="number"
      inputMode="numeric"
      aria-labelledby={labelledBy}
      aria-invalid={invalid}
      min={range.min}
      max={range.max}
      value={value}
      className={cn('no-spinner w-11 shrink-0 px-2', className)}
      onFocus={(event) => { event.target.select(); }}
      onChange={(event) => { onChange(event.target.value); }}
    />
  );
}

function CellEditor({ onClose, children }: { onClose: (refocus: boolean, cancelled: boolean) => void; children: ReactNode }) {
  const inside = useOutsideInteraction(() => { onClose(false, false); });
  const closeOnKey = (event: KeyboardEvent<HTMLDivElement>) => {
    const confirms = event.key === 'Enter' && event.target instanceof HTMLInputElement;
    const leaves = event.key === 'Escape' && event.target instanceof Node && event.currentTarget.contains(event.target);
    if (!confirms && !leaves) return;
    event.preventDefault();
    onClose(true, leaves);
  };
  return <div className="flex gap-1 pr-1" onKeyDown={closeOnKey} {...inside}>{children}</div>;
}

interface EditableCellProps {
  labelledBy: string;
  text: string;
  invalid?: boolean;
  disabled?: boolean;
  onClose?: (cancelled: boolean) => void;
  children: ReactNode;
}

export function EditableCell({ labelledBy, text, invalid = false, disabled = false, onClose, children }: EditableCellProps) {
  const buttonId = useId();
  const [editing, setEditing] = useState(false);
  const refocusRef = useRef(false);

  if (editing) {
    return (
      <CellEditor
        onClose={(refocus, cancelled) => {
          refocusRef.current = refocus;
          setEditing(false);
          onClose?.(cancelled);
        }}
      >
        {children}
      </CellEditor>
    );
  }
  return (
    <button
      ref={(button) => {
        if (button === null || !refocusRef.current) return;
        refocusRef.current = false;
        button.focus();
      }}
      id={buttonId}
      type="button"
      disabled={disabled}
      aria-labelledby={`${labelledBy} ${buttonId}`}
      className={cn(
        CELL_CLASSES,
        'flex items-center gap-2 text-left focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50',
        invalid && 'text-destructive-text',
      )}
      onClick={() => { setEditing(true); }}
    >
      {text}
      {!disabled && <PencilSolid className="size-3.5 shrink-0 text-muted-foreground/50" aria-hidden="true" />}
    </button>
  );
}

export function SelectCellTrigger({ labelledBy }: { labelledBy: string }) {
  return (
    <SelectTrigger aria-labelledby={labelledBy} className={cn(CELL_CLASSES, 'w-auto gap-2 bg-transparent')}>
      <SelectValue />
    </SelectTrigger>
  );
}
