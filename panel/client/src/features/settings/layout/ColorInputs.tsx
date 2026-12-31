import type { FieldControlProps } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';

const HEX_COLOR_LENGTH = 7;

interface ColorInputsProps {
  control: FieldControlProps;
  label: string;
  value: string;
  swatch: string;
  placeholder: string;
  disabled: boolean;
  onChange: (value: string) => void;
}

export function ColorInputs({ control, label, value, swatch, placeholder, disabled, onChange }: ColorInputsProps) {
  return (
    <div className="flex items-center gap-2">
      <input
        type="color"
        aria-label={label}
        value={swatch}
        disabled={disabled}
        onChange={(event) => { onChange(event.target.value); }}
        className="h-10 w-12 shrink-0 cursor-pointer rounded-md bg-field p-1 disabled:cursor-not-allowed disabled:opacity-50"
      />
      <Input
        {...control}
        value={value}
        placeholder={placeholder}
        spellCheck={false}
        maxLength={HEX_COLOR_LENGTH}
        disabled={disabled}
        onChange={(event) => { onChange(event.target.value); }}
        className="w-28 font-mono"
      />
    </div>
  );
}
