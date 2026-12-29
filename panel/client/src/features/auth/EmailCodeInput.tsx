import type { ComponentProps } from 'react';
import { Input } from '@/components/ui/Input';
import { cn } from '@/lib/utils';
import { verificationCodeInput } from '@/features/auth/verification-code';

type FixedInputProp = 'value' | 'onChange' | 'type' | 'inputMode' | 'autoComplete' | 'maxLength' | 'pattern';

interface EmailCodeInputProps extends Omit<ComponentProps<typeof Input>, FixedInputProp> {
  readonly value: string;
  readonly onChange: (code: string) => void;
  readonly codeLength: number | null;
}

export function EmailCodeInput({ value, onChange, codeLength, className, ...props }: EmailCodeInputProps) {
  return (
    <Input
      {...props}
      type="text"
      inputMode="numeric"
      autoComplete="one-time-code"
      value={value}
      onChange={(event) => { onChange(verificationCodeInput(event.target.value, codeLength)); }}
      className={cn('font-mono tracking-widest', className)}
    />
  );
}
