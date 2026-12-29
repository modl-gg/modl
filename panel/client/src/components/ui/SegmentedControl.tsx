import * as RadioGroupPrimitive from '@radix-ui/react-radio-group';
import { SEGMENT_ITEM_CLASSES, SEGMENT_LIST_CLASSES } from '@/components/ui/segment-styles';
import { cn } from '@/lib/utils';

export interface SegmentOption<T extends string> {
  readonly value: T;
  readonly label: string;
}

interface SegmentedControlProps<T extends string> {
  label: string;
  value: T | undefined;
  options: readonly SegmentOption<T>[];
  onValueChange: (value: T) => void;
  className?: string | undefined;
}

export function SegmentedControl<T extends string>({ label, value, options, onValueChange, className }: SegmentedControlProps<T>) {
  return (
    <RadioGroupPrimitive.Root
      aria-label={label}
      orientation="horizontal"
      value={value ?? ''}
      onValueChange={(next) => {
        const option = options.find((candidate) => candidate.value === next);
        if (option) onValueChange(option.value);
      }}
      className={cn(SEGMENT_LIST_CLASSES, 'grid w-full', className)}
      style={{ gridTemplateColumns: `repeat(${String(options.length)}, minmax(0, 1fr))` }}
    >
      {options.map((option) => (
        <RadioGroupPrimitive.Item
          key={option.value}
          value={option.value}
          className={cn(SEGMENT_ITEM_CLASSES, 'data-[state=checked]:bg-background data-[state=checked]:text-foreground data-[state=checked]:shadow-xs')}
        >
          {option.label}
        </RadioGroupPrimitive.Item>
      ))}
    </RadioGroupPrimitive.Root>
  );
}
