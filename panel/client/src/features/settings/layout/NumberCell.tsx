import { useState } from 'react';
import { EditableCell, NumberCellInput } from '@/components/ui/EditableCell';
import { clampedTo, inRange, wholeNumberOf, type WholeNumberRange } from '@/lib/whole-number';

interface NumberCellProps {
  labelledBy: string;
  text: string;
  range: WholeNumberRange;
  value: number;
  disabled: boolean;
  onChange: (value: number) => void;
}

export function NumberCell({ labelledBy, text, range, value, disabled, onChange }: NumberCellProps) {
  const [typed, setTyped] = useState<string | null>(null);
  const close = (cancelled: boolean) => {
    const entered = typed === null || cancelled ? Number.NaN : wholeNumberOf(typed);
    if (!Number.isNaN(entered) && entered !== value) onChange(clampedTo(entered, range));
    setTyped(null);
  };
  return (
    <EditableCell labelledBy={labelledBy} text={text} disabled={disabled} onClose={close}>
      <NumberCellInput
        labelledBy={labelledBy}
        range={range}
        value={typed ?? String(value)}
        invalid={typed !== null && !inRange(wholeNumberOf(typed), range)}
        className="w-20"
        onChange={setTyped}
      />
    </EditableCell>
  );
}
